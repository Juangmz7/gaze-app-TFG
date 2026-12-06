# Notification Service

## Overview
In-app notification inbox and push delivery of the platform (Java 25, Spring Boot 4, GraalVM native image). It consumes the domain events of `social-service` (`x.user.events`) and `post-command-service` (`x.post.events`), keeps its own read models of users and content in PostgreSQL, creates notifications (follows, likes, comments, replies, shares, collab requests) and delivers each one as a push notification to the recipient's registered devices through a provider-agnostic port, implemented with **Firebase Cloud Messaging** (Firebase Admin SDK) for Android and iOS. It uses the same **Domain-Driven Design** / **Hexagonal Architecture** (Domain, Application, Infrastructure layers) as `post-command-service`.

Current state (task 74): the inbox is filled from domain events and aggregated into inbox items (see "Inbox items (grouping)"), the app reads it page by page (`GET /api/notifications`, one item, unread count: see "Inbox endpoints") and marks the selected items as read (`POST /api/notifications/read`: see "Mark as read"); devices register their FCM registration tokens (`PUT`/`DELETE /api/notifications/devices`) and every inbox item is pushed per active device through Firebase Cloud Messaging when `notifications.push.enabled=true` (the dev cluster): the first activity at once, a burst coalesced into one trailing push that replaces the previous one in the phone tray (see "Grouped push" and "While the app is open"). With `false` (the default, and `infra/local`) nothing leaves the service and deliveries are closed as `SKIPPED`.

## Domains
- **Shared** (present): transactional outbox (`OutboxRelay`, `ImmediateOutboxSender`, `OutboxDestinationResolver`, `EventPublisher`), processed events (`ProcessedEventsRepository.insertIfAbsent`), RabbitMQ configuration (listener retry/DLQ policy, publisher confirms and returns, `__TypeId__` mapping), OAuth2 resource server security and the shared `ApiErrorResponse`, ShedLock, OpenTelemetry and the native-image runtime hints; keyset pagination (`PageLimit`, `KeysetPosition`, `KeysetPage`, `KeysetCursorCodec`) and the media read-SAS signer (`MediaReadUrlSigner`, Azure adapter in `shared/infrastructure/azure`) since task 72.
- **Notification** (present): the `Notification` aggregate (one factory per type, its `GroupKey`), the inbox items (`notification_groups`), `CreateNotificationUseCase` / `RemoveNotificationsUseCase`, one use case per source event that resolves the recipient, the three RabbitMQ listeners, the inbox read side (`NotificationController`, `ListNotificationsUseCase`, `GetNotificationUseCase`, `CountUnreadNotificationsUseCase`) and mark as read (`NotificationIds`, `MarkNotificationsReadUseCase`).
- **User** (present): read model of users (username, bare picture URL, account status) and blocks.
- **Content** (present): read model of posts (owner, caption, cover thumbnail), comments (post, author, replied comment, 100-character preview) and collabs (owner, title, status).
- **Device** (present): push tokens of each user (`user_devices`), register / unregister endpoints, deactivation of tokens the provider rejects.
- **Push** (present): the `PushNotificationSender` port, `DisabledPushNotificationSender`, the `push_deliveries` queue keyed by inbox item (scheduling with `PushGroupingPolicy`, immediate and scheduled dispatchers, retries, retention) and the message renderer.

## Notification types
| Type | App filter | Created by | Recipient | Actor | Target |
|---|---|---|---|---|---|
| `FOLLOW` | other | `rk.user.follow.created` | followed user | follower | - |
| `POST_LIKE` | likes | `rk.post.like.created` | post owner | liker | post |
| `POST_COMMENT` | comments | `rk.post.comment.created` | post owner (for a reply: only when neither the replier nor the replied author) | commenter | post + new comment |
| `COMMENT_REPLY` | comments | `rk.post.comment.created` with `replyTo` | author of the replied comment | replier | post + reply |
| `COMMENT_LIKE` | likes | `rk.post.comment.like.created` | comment author | liker | post + comment |
| `POST_SHARE` | other | `rk.post.share.created` | post owner | sharer | post |
| `COLLAB_REQUEST` | collaborations | `rk.post.collab.request.created` | collab owner | requester | collab |
| `COLLAB_REQUEST_ACCEPTED` / `_DECLINED` | collaborations | `rk.post.collab.request.accepted` / `.declined` | requester | `acceptedBy` / `declinedBy` | collab |

No notification is created for the actor themselves, across a block (either direction), for a recipient that is deleted or not `ACCEPTED` in the users read model, or about deleted content. A notification row stores ids only; usernames, pictures, captions, previews and titles are joined from the read models when it is rendered, so they always show current data. Duplicates are impossible: unique `(source_event_id, recipient_id)` and unique `(recipient_id, dedup_key)` (type + actor + targets).

Undoing an action deletes its notification, read or not: unlike, comment unlike, share deleted, unfollow; a join request that is cancelled, accepted or declined removes the owner's `COLLAB_REQUEST`. Deleted content removes its notifications (`rk.post.deleted`, `rk.post.comment.deleted` plus the reply notifications of its replies, `rk.post.collab.deleted`), `rk.user.deleted` removes every notification the user received or caused, and `rk.user.block.created` removes the notifications between both users.

## Device endpoints
Authenticated with the Keycloak JWT; the user is always the token's subject. 401 without a token on every `/api/notifications` path.

| Method and path | Body | Answer |
|---|---|---|
| `PUT /api/notifications/devices` | `{"token": "<FCM registration token>", "platform": "IOS" \| "ANDROID"}` | `200 {"deviceId": "<uuid>"}`. Idempotent: the same token always keeps its `deviceId`. A token registered by another user moves to the caller (shared phone, re-login) and becomes active again. |
| `DELETE /api/notifications/devices` | `{"token": "<push token>"}` | `204`, also when the caller has no device with that token (another user's device is never touched). Call it on logout. |

Errors use the shared body (`errorCode`): `400 invalid_device_token` when the token is missing, blank, longer than 2048 characters, contains whitespace or anything other than visible ASCII; `400 VALIDATION_ERROR` when `platform` is missing or unknown; `401 INVALID_JWT` without a valid token. The token is opaque (the service never parses it) and is never logged in full. It must be an **FCM registration token on both platforms** (see "Push provider" below); an Expo push token (`ExponentPushToken[...]`) is accepted by the endpoint but its first push fails with `INVALID_TOKEN` and the device is deactivated.

## Push delivery
A push is about an **inbox item** (see "Inbox items (grouping)"), not a single notification. Each new activity of an item schedules its push in the same transaction (a crash cannot lose it; a recipient without devices gets the item and no delivery): one `PENDING` `push_deliveries` row per **active** device of the recipient and item, due now or later (see "Grouped push"). After commit the immediate dispatcher sends the item's deliveries that are already due on the application task executor; the scheduled dispatcher (every `notifications.push.dispatcher.fixed-delay-ms`) sends whatever becomes due: trailing (coalesced) pushes, retries, deliveries whose process stopped before sending, and `PROCESSING` rows whose lease (`lock-timeout`) expired. Claims use `FOR UPDATE SKIP LOCKED`, so several instances never send the same delivery. The provider is never called inside a database transaction or on a RabbitMQ listener thread. Every time the scheduling depends on comes from the service clock.

Right before sending, the dispatcher re-reads the delivery and renders the item **as it is then** (latest actor, number of actors, latest comment). The delivery is closed as `SKIPPED` without sending when every activity of the item was removed (undo, block, deleted content: the item no longer exists), when the user read the item in the app after the delivery was scheduled (`read_at` at or after `first_pending_at`), or when the device was unregistered, deactivated or registered by another user. A `SENT` delivery records the item's `last_pushed_at` (the cooldown counts from it). Outcomes of the provider port (`PushSendResult`):

| Result | Delivery |
|---|---|
| `SENT` | `SENT` (`sent_at`) |
| `RETRYABLE_FAILURE` (or the sender throws) | back to `PENDING` with `next_attempt_at` = now + `initial-backoff` doubled per attempt (max `max-backoff`); `FAILED` after `max-attempts`. New activity of the item does not move a retry: the back-off owns it, and the retry renders the item as it is then. If new activity already gave the device a newer `PENDING` delivery while this one was being sent, this one is closed `SKIPPED` (the newer one sends the item). |
| `INVALID_TOKEN` | `FAILED` and the device is deactivated (no later notification is queued for it until it registers again) |
| `PERMANENT_FAILURE` | `FAILED` |
| `SKIPPED` (disabled sender) | `SKIPPED` |

FCM answers map to these results as follows. `UNREGISTERED` and `SENDER_ID_MISMATCH` give `INVALID_TOKEN`. `INVALID_ARGUMENT` and `THIRD_PARTY_AUTH_ERROR` give `PERMANENT_FAILURE`; the second is logged at ERROR, because it means the APNs key of the Firebase project is missing or wrong. `UNAVAILABLE`, `INTERNAL`, `QUOTA_EXCEEDED`, timeouts, I/O errors and any unknown code give `RETRYABLE_FAILURE`. `last_error` holds only the code (`fcm UNREGISTERED`, `fcm I/O error DEADLINE_EXCEEDED`), never FCM's message.

`SENT`, `FAILED` and `SKIPPED` rows older than `notifications.push.retention.period` are deleted by a daily ShedLock job.

**Payload for the mobile app** (one FCM v1 message per device):

| Field | Content |
|---|---|
| title | one actor: `New follower`, `New like` (post or comment), `New comment`, `New reply`, `New repost`; several actors: `New followers`, `New likes`, `New comments`, `New replies`, `New reposts`; collab types: `Collaboration request`, `Request accepted`, `Request declined` |
| body | rendered from the item when the push is sent. `{actors}` is `{actor}` for one actor, `{actor} and {otherActor}` for two, `{actor} and {n-1} others` for three or more (`{actor}` = the latest actor's current username, `Someone` if unknown or deleted; an unknown second actor reads `{actor} and 1 other`). Texts: `{actors} started following you`, `{actors} liked your post`, `{actors} commented: {preview}`, `{actors} replied to your comment: {preview}`, `{actors} liked your comment: {preview}`, `{actors} reposted your post`, `{actor} wants to join {collabTitle}`, `{actor} accepted your request to join {collabTitle}`, `{actor} declined your request to join {collabTitle}`. `{preview}` is the latest comment's (comments, replies) or the liked comment's; previews and titles are cut at 100 characters with `…`; without a preview the text ends after the verb (`{actors} commented on your post`). Example burst: `alice liked your post`, then `erin and 4 others liked your post`. |
| badge | the recipient's number of unread inbox items |
| collapse / thread key | `group:{itemId}` for every push of an item. Android: notification `tag` (a new push **replaces** the previous one of the item in the tray) and `collapse_key` (only collapses messages still queued while the device is offline). iOS: `thread-id` and the `apns-collapse-id` header (replaces). The tray keeps one notification per item, overwritten by the newer text. |
| data | strings, only the present keys: `notificationId` (**the inbox item id**, the `id` of the inbox endpoints), `type` (the notification type), `category` (`likes`, `comments`, `collaborations`, `other`, as the item's `category`), `actorId` (latest actor), `actorCount`, `postId`, `commentId` (latest comment for comments and replies, the liked comment for comment likes), `collabId`, `lastActivityAt` (ISO-8601 instant, the item's `createdAt`) |
| time to live | `notifications.push.ttl`: Android `ttl`, iOS `apns-expiration` (now + ttl, epoch seconds) |
| Android | `priority: high` |
| iOS | `aps.badge` = unread inbox items, `aps.sound: default` |

Deep link from `data` (tap on the notification): post types (`POST_LIKE`, `POST_SHARE`) open `video/{postId}`; comment types (`POST_COMMENT`, `COMMENT_REPLY`, `COMMENT_LIKE`) open the post with its comments open, flashing `commentId`; `FOLLOW` opens the profile of `actorId`; collab types open the profile (of `actorId`, the requester or the owner who answered), where the request is handled.

The payload never carries emails, picture URLs or signed URLs.

## Grouped push
Bursts of likes or comments on the same item do not send one push each. Per item (`notifications.push.grouping.*`):
- **Leading edge**: when the item has no pending or in-flight delivery and its last push is older than `cooldown` (or it was never pushed), the activity is pushed **at once** (a single like arrives immediately).
- **Trailing push**: otherwise the activity is coalesced into the item's one `PENDING` delivery per device, due at `max(last_pushed_at + cooldown, min(now + quiet-period, first_pending_at + max-wait))`. Every new activity moves it back by the quiet period, but never beyond `max-wait` after the first pending activity, so a continuous stream still produces a push about every `max-wait`. A delivery that is already due, or a retry waiting for its back-off, keeps its time.
- Collab types are never grouped: each request is its own item and is pushed at once.
- Defaults: quiet period 30 s, max wait 2 min, cooldown 1 min. Five likes within 10 seconds give two pushes: `alice liked your post` at once and `erin and 4 others liked your post` when the cooldown ends (60 s after the first one, so the cooldown, not the quiet period, decides the time of a short burst), both with the same collapse key. The trailing push goes out with the next run of the scheduled dispatcher after it is due (up to `fixed-delay-ms` later).
- Known limit: undoing only the new activity of a burst (the first like stays) still sends the trailing push, with the same text as the first one, which replaces it in the tray. Undoing every activity deletes the item and skips the push.

## While the app is open (foreground contract)
There is no websocket or SSE: FCM is the only real-time channel. The mobile app implements this (a task of the mobile repo):
- When a push arrives with the app in the foreground (`onMessage` of `@react-native-firebase/messaging`, or the equivalent), the system tray shows nothing by default on Android and iOS; the app shows its own **in-app banner** at the top with `notification.title` / `notification.body`. Tapping it follows the same deep link as a tray tap.
- It then **upserts the item by `data.notificationId`** in its inbox cache: `GET /api/notifications/{notificationId}` (see "Inbox endpoints") returns the current item, which replaces the cached item with that `id`, or is inserted, and moves to the top (newest `createdAt` first). On `404 notification_not_found` (the item was removed meanwhile) the app drops it from the cache. When the inbox screen is open the list updates by itself; no manual refresh is needed.
- The tab badge takes the push's badge (iOS `aps.badge`), or `GET /api/notifications/unread-count`.
- In-app updates follow the same debounce as the tray: one push at the start of a burst and one trailing push, so the list updates at most twice per burst and item. Activity that was coalesced is visible on the next list load or trailing push.

## Push provider (Firebase Cloud Messaging)
The adapter (`push/infrastructure/fcm`) sends with the Firebase Admin SDK (`firebase-admin` 9.12.0) to FCM's HTTP v1 API; iOS goes through FCM's APNs bridge, so the service has a single provider for both platforms.

**For the mobile team (Expo / React Native):**
- Register the **FCM registration token** on both platforms, never an Expo push token: `ExponentPushToken[...]` only works with Expo's push service, which this backend does not call.
- The app needs Firebase configured (`google-services.json` on Android, `GoogleService-Info.plist` on iOS, through a development build: Expo Go cannot do this). For example `@react-native-firebase/messaging` (`messaging().getToken()`, also on iOS) or `expo-notifications` `getDevicePushTokenAsync()`. On Android that call returns the FCM token. On iOS it returns the raw APNs token, which FCM does not accept: use the Firebase SDK's token there.
- Send the token with `PUT /api/notifications/devices` at login and whenever it refreshes (`onTokenRefresh`), and `DELETE` it at logout.
- iOS: the **APNs authentication key** (.p8) must be uploaded to the Firebase project (Project settings > Cloud Messaging); without it FCM answers `THIRD_PARTY_AUTH_ERROR` and every iOS push fails.
- Read `data` for the deep link and use the collapse key behaviour above (one tray entry per post / collab / follower).

**Enabling it** (`notifications.push.enabled=true`, env `NOTIFICATIONS_PUSH_ENABLED`; it is read at startup, so it also works in the native image):
1. Create a Firebase project, add the Android and iOS apps, upload the APNs key, and create a service account key (Project settings > Service accounts > Generate new private key). It is a secret: never commit it, never put it in an image or an env var value.
2. Kubernetes (dev): copy the key to `infra/local/app/secrets/fcm/service-account.json` (git-ignored, the same file as step 3). `bootstrap.sh` and `start.sh` run `infra/k8s/bootstrap/app-secrets.sh`, which creates or updates the Secret `notification-service-dev/notification-service-fcm` from it and restarts the service when the key changed. The key is required: if it is missing, is not a service-account key, or its `project_id` differs from `FCM_PROJECT_ID`, both scripts stop before starting k3s (`app-secrets.sh --check` only validates); run the script on its own after replacing the key (`FCM_KEY_FILE` reads another path). By hand: `kubectl -n notification-service-dev create secret generic notification-service-fcm --from-file=service-account.json=<path to the key>`. The chart mounts it read-only at `/var/run/secrets/fcm/service-account.json` (`FCM_CREDENTIALS_PATH`). Set `FCM_PROJECT_ID` in `values-dev.yaml` to the project id. The dev values already enable push and allow HTTPS egress to Google. Prod: the same Secret from External Secrets / Vault, see `values-prod.yaml`.
3. Local (`infra/local/app`): copy the key to `infra/local/app/secrets/fcm/service-account.json` (git-ignored; `chmod 644`, the container runs as uid 10001), set `NOTIFICATIONS_PUSH_ENABLED=true` and `FCM_PROJECT_ID` in `infra/local/.env`. From the IDE, export `NOTIFICATIONS_PUSH_ENABLED`, `FCM_CREDENTIALS_PATH` and `FCM_PROJECT_ID`.

With push enabled and a missing or unreadable key file, no project id, or a project id that differs from the key's `project_id`, the service stops at startup with an error naming `notifications.push.fcm.credentials-path` / `project-id`. With push disabled, no Firebase code runs and no credentials are read. Tests never call FCM: they use a fake gateway or the SDK on a mock HTTP transport.

## Consumed events
| Queue | Exchange | Routing keys |
|---|---|---|
| `q.notification-service.user.fast` | `x.user.events` | `rk.user.registered`, `rk.user.updated`, `rk.user.block.created`, `rk.user.follow.created` |
| `q.notification-service.user.slow` | `x.user.events` | `rk.user.deleted`, `rk.user.block.deleted`, `rk.user.follow.deleted` |
| `q.notification-service.post` | `x.post.events` | `rk.post.created`, `.updated`, `.deleted`; `rk.post.like.created`/`.deleted`; `rk.post.comment.created`/`.updated`/`.deleted`; `rk.post.comment.like.created`/`.deleted`; `rk.post.share.created`/`.deleted`; `rk.post.collab.opened.post-created`/`.existing-post`, `rk.post.collab.closed`, `rk.post.collab.deleted`; `rk.post.collab.request.created`/`.accepted`/`.declined`/`.deleted` |

Each queue has its DLQ (`<queue>.dlq`). An invalid message (missing field, malformed JSON, unknown `__TypeId__`) goes to the DLQ without side effects; an event about a post, comment or collab that is not projected yet is retried (2 retries) and then dead-lettered. The consumer classes keep the producers' simple class names (`__TypeId__`). `CommentUpdatedEvent` has no envelope: its id and correlation id are the AMQP message id and correlation id.

## Inbox items (grouping)
The inbox does not show one row per like or comment. It shows **inbox items** (`notification_groups`): every notification of the same recipient, the same type and the same group key is aggregated into one item, displayed as "userx and 4 others liked your post".

| Type | Group key | Meaning |
|---|---|---|
| `POST_LIKE`, `POST_COMMENT`, `POST_SHARE` | `post:{postId}` | one item per post and type: likes, comments and reposts of the same post are three different items |
| `COMMENT_REPLY` | `comment:{repliedCommentId}` | the replies to one of your comments |
| `COMMENT_LIKE` | `comment:{commentId}` | the likes of one of your comments |
| `FOLLOW` | `day:{yyyy-MM-dd}` (UTC day of the event) | the new followers of one day |
| `COLLAB_REQUEST`, `COLLAB_REQUEST_ACCEPTED`, `COLLAB_REQUEST_DECLINED` | `notification:{notificationId}` | never grouped: each request keeps its own Accept / Decline |

An item carries:
- the latest actor and latest notification (by event time, then id) and the targets of that latest notification: `postId`; `commentId` = the latest comment or reply for `POST_COMMENT` / `COMMENT_REPLY` (the app deep-links to it), the liked comment for `COMMENT_LIKE`; `collabId`;
- `actorCount`: how many distinct people did it and still do (a person commenting twice counts once);
- `lastActivityAt`: the time of the newest notification (the inbox order);
- `readAt` (null = unread) and its `category` (likes, comments, collaborations, other).

Rules:
- **A new activity** (a new like, comment, follow...) updates the item (latest actor, count, time), marks it **unread** again and moves it to the top.
- **An undo or a removal** (unlike, unfollow, deleted comment / post / collab, block, deleted user) recomputes the item from the notifications that are left: the count drops, the latest actor and the time go back to the remaining ones, and the read state does not change. An item with nothing left is deleted.
- An event delivered late (older than the item's last activity) is counted but does not become the latest actor or move the item.
- **Read state lives on the item**, not on single notifications. The push badge is the number of unread items.

The individual notifications stay stored: they decide undo and deduplication, and every item is recomputed from them in the same transaction (never a counter incremented by one), so redelivered, undone or concurrent events cannot make an item drift.

## Inbox endpoints
Authenticated with the Keycloak JWT (`401 INVALID_JWT` without one); the inbox is always the token subject's, never a request value. The routes are served through the gateway at `/api/notifications`. Requests are in `client-queries-templates/notification-service/inbox`.

| Method and path | Answer |
|---|---|
| `GET /api/notifications?filter=&cursor=&limit=` | `200 { items: Item[], nextCursor: string \| null, unreadCount: number }`: one page of inbox items, **newest activity first**, read and unread together (each with its `read` flag). |
| `GET /api/notifications/{id}` | `200 Item`: the same shape for one item of the caller, to upsert it when a push arrives while the app is open (`data.notificationId` of a push is this item `id`, see "While the app is open"). |
| `GET /api/notifications/unread-count` | `200 { unreadCount: number }`: unread items of every category, for the tab badge (the same count as the list's `unreadCount` and the push badge). |

Parameters of the list (all optional, sent as text):
- `filter`: `all` (default) \| `likes` \| `comments` \| `collaborations`, lowercase as the app's `NotificationFilter`. `likes` lists `POST_LIKE` and `COMMENT_LIKE`, `comments` lists `POST_COMMENT` and `COMMENT_REPLY`, `collaborations` lists the three `COLLAB_*` types; `FOLLOW` and `POST_SHARE` (category `other`) only appear with `all`. Anything else: `400 invalid_filter`.
- `limit`: a whole number from 1 to 50, default 20, else `400 invalid_limit`.
- `cursor`: the `nextCursor` of the previous page, sent back unchanged (opaque; it encodes the last item's activity time and id). A cursor of another filter is accepted but means nothing to it: restart from the first page when the filter changes. Malformed: `400 invalid_cursor`. `nextCursor` is `null` on the last page.

Item:

| Field | Meaning |
|---|---|
| `id` | the inbox item (group) id: the id the app keeps, deduplicates by and marks as read (`POST /api/notifications/read`) |
| `type` | `FOLLOW`, `POST_LIKE`, `POST_COMMENT`, `COMMENT_REPLY`, `COMMENT_LIKE`, `POST_SHARE`, `COLLAB_REQUEST`, `COLLAB_REQUEST_ACCEPTED`, `COLLAB_REQUEST_DECLINED` |
| `category` | `likes`, `comments`, `collaborations` or `other`: the filter that lists the item |
| `createdAt` | ISO-8601 time of the item's **last activity** (what "time ago" shows; the list order) |
| `read`, `readAt` | read flag and when it was read (`null` while unread); a new activity makes the item unread again |
| `actor` | `{ userId, username, pictureUrl }`, the latest actor; `username` and `pictureUrl` are `null` when the user is unknown to the service or deleted (show the fallback avatar / "Someone") |
| `actorCount` | distinct people behind the item ("alice and `actorCount - 1` others") |
| `post` | `{ postId, caption, coverThumbnailUrl }` for `POST_LIKE`, `POST_COMMENT`, `COMMENT_REPLY`, `COMMENT_LIKE`, `POST_SHARE`, else `null`; `caption` and `coverThumbnailUrl` may be `null` |
| `commentId`, `preview` | for `POST_COMMENT` / `COMMENT_REPLY` the latest comment or reply (deep link and flash target), for `COMMENT_LIKE` the liked comment; else `null`. `preview` = the first 100 characters, may be `null` |
| `collabId`, `collabTitle` | for the `COLLAB_*` types, else `null`; `collabTitle` may be `null` |

Every field is always present (`null` when it does not apply). `pictureUrl` and `coverThumbnailUrl` are read-signed URLs of the private media container (see "Media URLs"); keep them only as long as their SAS is valid, the next fetch returns fresh ones.

Paging contract: an item **moves to the top** when it gets new activity, also while the user is paging. The cursor marks a position in the list, so a moved item is not repeated on the next pages; it shows up again on refresh (first page) or through `GET /api/notifications/{id}`. Deduplicate by `id` when merging pages. Content that was undone or deleted (unlike, deleted post or comment, block, deleted user) is never listed: its item is recomputed or removed with it.

Errors use the shared body (`errorCode`): `400 invalid_filter` / `invalid_limit` / `invalid_cursor`; `404 notification_not_found` for an unknown id **and for another user's item** (never 403); `400 VALIDATION_ERROR` for a malformed id; `401 INVALID_JWT`.

**Switching the mobile mocks** (`src/api/mocks/types.ts`): the shapes follow the mock types, so the switch is a mapping of types.

| Mock (`MockNotification`) | Real item |
|---|---|
| `type: 'like'` / `'comment'` / `'comment_like'` / `'follow'` / `'collab_request'` | `POST_LIKE` / `POST_COMMENT` / `COMMENT_LIKE` / `FOLLOW` / `COLLAB_REQUEST` (uppercase) |
| - | new types: `COMMENT_REPLY` (a reply to your comment: render like a comment, "replied to your comment"), `POST_SHARE` (a repost of your post: post item, no comment), `COLLAB_REQUEST_ACCEPTED` / `COLLAB_REQUEST_DECLINED` (the answer to your request: collab item, no Accept / Decline) |
| `collab_request.requester` | `actor` (same `UserSummary` shape, every type uses `actor`) |
| - | `actorCount`, `category`, `readAt` (new) |
| `UserSummary.username: string`, `preview: string` | may be `null` (unknown or deleted actor, missing preview) |
| fields present per union member | every field present on every item, `null` when not applicable |
| `createdAt` | the item's last activity (an item aggregates several notifications, see "Inbox items") |
| `listNotifications({ filter, cursor })` | the same, plus optional `limit` (1..50, default 20); `unreadCount` counts every category whatever the filter |

## Mark as read
`POST /api/notifications/read`, authenticated like the inbox (`401 INVALID_JWT` without a token); only the caller's items can change. The app's "Mark all read" selection calls it with the ids of the items the user left ticked (`markNotificationsRead(ids)` in `src/api/endpoints/notifications.ts`). Request: `client-queries-templates/notification-service/inbox/markNotificationsRead.yml`.

```json
{ "ids": ["<item id>", "<item id>"], "upTo": "2026-12-03T10:15:30.123456Z" }
```

| Field | Meaning |
|---|---|
| `ids` | 1 to 100 entries, each an item `id` from the list (canonical UUID `8-4-4-4-12`, either case); duplicates are collapsed (the 100 counts entries as sent). Anything else: `400 invalid_notification_ids`, and nothing is marked |
| `upTo` | optional ISO-8601 instant, default the server's now: the moment the client loaded those items. An item whose last activity is **after** `upTo` got activity the user has not seen (a new like reopened it and moved it to the top) and **stays unread**. A value after the server's now counts as now. Malformed: `400 VALIDATION_ERROR` |

Answer `200 { "unreadCount": number }`: the new badge (the same count as `GET /api/notifications/unread-count`), so the app does not need another call. Ids of other users and unknown ids (an item removed meanwhile) are ignored without an error; repeating the call changes nothing and answers the same count. The ticked items are marked in one database statement whatever their number.

For the mobile app:
- `markNotificationsRead(ids)` should return the answer's `unreadCount` (today it returns `void` and the screen refetches); set the badge from it.
- Send **`upTo` = the newest `createdAt` among the loaded items** (every page of the selection). It comes from the server's clock, so a phone clock that is behind cannot leave seen items unread, and any item that got new activity after the load has a later `createdAt` and stays unread.
- A selection over several loaded pages can hold more than 100 ids: send it in chunks of 100 (the last answer has the final `unreadCount`).
- After the call, an item that stayed unread because of new activity shows at the top with `read: false` on the next refresh; the optimistic update should not hide it.

## Media URLs (read SAS)
Actor pictures and post covers are stored bare in the read models (`users.picture_url`, `posts.cover_thumbnail_url`), as social-service and post-command-service publish them, and are **read-signed on the way out** by `NotificationResponseMapper`, never stored, cached or logged signed. The signer is a copy of social-service's (`shared/infrastructure/azure`, Azure SDK `azure-storage-blob` / `azure-identity`, the same versions): `sp=r`, `sr=b`, HTTPS only unless the account is plain-HTTP Azurite, only URLs of the configured account and container (other URLs, and `null`, unchanged); fixed windows of `azure.storage.read-sas-window` (24 h) counted from the epoch, `st` = window start - 5 min, `se` = window start + 2 windows, so a URL is byte-identical for a whole window and the app's image cache keeps working. Signing is a local HMAC: Azurite signs with its well-known account key; in the cloud one user delegation key per window is fetched through Workload Identity (`DefaultAzureCredential`), the previous one is kept as a fallback and a failed fetch is retried at most every 30 s. The Azure SDK types stay in `shared/infrastructure/azure` (`AzureStorageIsolationTest`); the rest of the service uses the `MediaReadUrlSigner` port.

## Key Design Choices
1. **Copy of post-command-service's mechanisms**: the shared kernel is the same code, renamed to `com.app.notificationservice`, so both services behave the same (outbox, idempotency, retries, security, observability).
2. **Event-Driven**: every published event goes through the outbox (`x.notification.events`); every consumed event is deduplicated by its message id in `processed_events`.
3. **Local read models**: recipients are resolved from this service's own PostgreSQL projections, never by calling another service.
4. **Native image**: built with GraalVM like post-command-service; keys that decide which beans exist live in `application.yaml`. The push sender is chosen at startup instead, so `NOTIFICATIONS_PUSH_ENABLED` works in the native image. `FcmRuntimeHints` registers the SDK's JSON model classes for reflection.

## How to run locally
1. Start the backing services from `infra/local` (`docker compose up -d`): PostgreSQL `notification_postgres` (host port `5437`, database `notification_service_db`, user `notification_user`, password `NOTIFICATION_POSTGRES_PASSWORD` in `infra/local/.env`), RabbitMQ and Grafana LGTM; Keycloak from `infra/local/app/compose.yaml`.
2. From the IDE: `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` (port `8083`; `application-dev.yaml` uses the dev password `super_secret_notification_postgres_password_123`, which `NOTIFICATION_POSTGRES_PASSWORD` must match).
3. Containerized: `docker compose --env-file .env -f app/compose.yaml up -d --build notification-service` from `infra/local`. It listens on `8083` inside the container and is published on the host's `NOTIFICATION_SERVICE_PORT` (default `8084`, because post-query-service already takes the host's `8083`).
4. Tests: `./test.sh` (Docker required: Testcontainers PostgreSQL, RabbitMQ and Grafana LGTM).

## Ports
| What | Port |
|---|---|
| HTTP API and Actuator (dev, prod, container) | `8083` |
| Containerized service on the host (`infra/local/app`) | `8084` (`NOTIFICATION_SERVICE_PORT`) |
| PostgreSQL on the host (`infra/local`) | `5437` (`NOTIFICATION_POSTGRES_PORT`) |

## Configuration
| Key (env var) | Default | Meaning |
|---|---|---|
| `spring.security.oauth2.resourceserver.jwt.issuer-uri` (`KEYCLOAK_ISSUER_URI`) | `http://localhost:8080/realms/auth-service` | Expected token issuer. |
| `spring.security.oauth2.resourceserver.jwt.jwk-set-uri` (`KEYCLOAK_JWK_SET_URI`) | Keycloak's local JWKS URL | Where the signing keys are fetched. |
| `outbox.relay.fixed-delay-ms` | `40000` | Delay of the scheduled outbox relay (recovery path; the immediate send runs after each commit). |
| `outbox.cleanup.cron` | `0 0 3 * * *` | Deletion of processed outbox rows older than 7 days. |
| `notifications.push.enabled` (`NOTIFICATIONS_PUSH_ENABLED`) | `false` | `true`: send through Firebase Cloud Messaging (credentials required). `false`: every delivery is closed as `SKIPPED`, no Firebase initialization, no credentials read. Read at startup (not a build-time condition), so the native image can be switched by env var. |
| `notifications.push.fcm.credentials-path` (`FCM_CREDENTIALS_PATH`) | empty | Path of the Firebase service-account JSON (a mounted secret file). Required when enabled. |
| `notifications.push.fcm.project-id` (`FCM_PROJECT_ID`) | empty | Firebase project the messages are sent through. Required when enabled. |
| `notifications.push.fcm.connect-timeout` / `read-timeout` | `PT5S` / `PT10S` | FCM HTTP timeouts (the read timeout is also the write timeout). The SDK itself retries an HTTP 503 up to 4 times, honouring `Retry-After`, before the dispatcher's back-off applies. |
| `notifications.push.ttl` | `PT24H` | Time-to-live handed to FCM. |
| `notifications.push.dispatcher.fixed-delay-ms` / `initial-delay-ms` | `10000` / `10000` | Scheduled dispatcher (trailing pushes, retries, recovery). |
| `notifications.push.dispatcher.batch-size` | `100` | Deliveries claimed per scheduled run (and per item on the immediate path). |
| `notifications.push.grouping.quiet-period` / `max-wait` / `cooldown` | `PT30S` / `PT2M` / `PT1M` | Debounce of the pushes of one item (see "Grouped push"). Validated at startup: quiet period and max wait positive, quiet period not longer than max wait, cooldown not negative. |
| `notifications.push.dispatcher.max-attempts` | `5` | Attempts before a retryable failure becomes `FAILED`. |
| `notifications.push.dispatcher.lock-timeout` | `PT60S` | Lease of a claimed delivery; an expired `PROCESSING` row is reclaimed. |
| `notifications.push.dispatcher.initial-backoff` / `max-backoff` | `PT30S` / `PT30M` | Exponential back-off between attempts. |
| `notifications.push.retention.cron` / `period` | `0 30 3 * * *` / `P7D` | Deletion of finished deliveries (ShedLock `pushDeliveryRetentionJob`, `lock-at-most-for` `PT55M`, `lock-at-least-for` `PT5M`, `batch-size` `1000`, `max-batches-per-run` `50`). |
| `azure.storage.account-url` (`AZURE_STORAGE_ACCOUNT_URL`) | dev: `http://127.0.0.1:10000/devstoreaccount1` (Azurite); prod: required | Blob endpoint of the media account (the one of post-command-service). Only URLs of this account and container are signed. |
| `azure.storage.container` (`AZURE_STORAGE_CONTAINER`) | dev: `post-media-dev`; prod: required | Media container. |
| `azure.storage.read-sas-window` (`MEDIA_READ_SAS_WINDOW`) | `PT24H` | Signing window, 1 min to 72 h; a SAS lasts two windows. |
| `azure.storage.use-account-key` / `account-key` (`AZURE_STORAGE_ACCOUNT_KEY`) | dev: `true` / Azurite's well-known key; prod: `false` | Account-key signing, only accepted with an `http` (Azurite) account URL. Prod signs with a user delegation key (Workload Identity). |
| `rabbitmq.exchange.user.events` / `post.events` / `notification.events` | `x.user.events` / `x.post.events` / `x.notification.events` | Exchanges declared (each with its `.dlx`). |
| `rabbitmq.queue.user.fast` / `user.slow` / `post` | `q.notification-service.user.fast` / `.user.slow` / `.post` | Consumed queues (see "Consumed events"). |
| `rabbitmq.rk.user.*` / `rabbitmq.rk.post.*` | the producers' routing keys | Bindings of the consumed queues. |
| prod: `POSTGRES_HOST`, `POSTGRES_PORT`, `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | required | Datasource (`application-prod.yaml`, `ddl-auto: validate`). |
| prod: `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD` | required (port `5672`) | Broker. |
| prod: `OTEL_EXPORTER_OTLP_ENDPOINT`, `OTEL_SAMPLING_PROBABILITY` | required, `0.1` | OTLP HTTP export of traces, metrics and logs. |

## Schema
`src/main/resources/db/schema/notification-service-prod.sql`: idempotent script applied before each prod deployment (prod validates the entities against it). Part 1 is the final shape (`CREATE ... IF NOT EXISTS`): `processed_events` (+ `idx_processed_events_correlation_id`), `outbox_event` (+ partial `idx_outbox_event_unfinished`) and `shedlock`, the same definitions as post-command-service; `notifications` (unique keys above, `group_id`, `idx_notifications_recipient_created_at_id`, indexes on `post_id`, `comment_id`, `collab_id`, `actor_id`, `group_id`); `notification_groups` (`uk_notification_groups_recipient_type_group_key`, `idx_notification_groups_recipient_last_activity_at_id`, `idx_notification_groups_recipient_category_last_activity_at_id`, partial `idx_notification_groups_recipient_unread`); the read models `users`, `blocks`, `posts`, `comments` (+ `idx_comments_reply_to`) and `collabs`; `user_devices` (`uk_user_devices_token`, `idx_user_devices_user_id`) and `push_deliveries` (one row per item and device: `group_id`, `first_pending_at`; partial `idx_push_deliveries_unfinished` on `next_attempt_at`, `idx_push_deliveries_created_at`), with no foreign keys between them. Read-model upserts never go backwards (`last_event_at`) and content deletions are soft. Part 2 holds the tracked migrations of later changes. Task 71 adds `notifications.group_id`, backfills the groups of existing notifications (their read state comes from the old per-notification `read_at`: an item is read only when all its notifications were) and then drops `notifications.read_at` and `idx_notifications_recipient_unread`; re-running it changes nothing. Task 74 adds `notification_groups.last_pushed_at` and moves `push_deliveries` from the notification to the item: `group_id`, `first_pending_at`, the partial unique `uk_push_deliveries_group_device_pending (group_id, device_id) WHERE status = 'PENDING'` and the partial `idx_push_deliveries_group_unfinished`. Rows of the old shape are migrated while `notification_id` exists: `last_pushed_at` from each item's newest `SENT` delivery, finished rows deleted (only the retention job read them), unfinished rows mapped to their notification's item (`first_pending_at` = `created_at`; rows whose notification is gone are deleted), several `PENDING` rows of one item and device coalesced into the one due first; then `uk_push_deliveries_notification_device` and `notification_id` are dropped. `NotificationProductionSchemaValidationIT` applies it twice to an empty PostgreSQL and boots Hibernate with `validate`.

## Deployment
- Docker: `Dockerfile` (GraalVM native image, multi-stage, non-root, `/app/notification-service`).
- CI: `.github/workflows/notification-service-ci.yml` (tests on every push and PR, native build on PRs, push of `docker.io/juangmz7/notification-service` on `main`).
- Kubernetes: `infra/k8s/services/notification-service/values{,-dev,-prod}.yaml`, routed at `/api/notifications`. The Secret `notification-service-fcm` (key `service-account.json`) is mounted read-only through the chart's `secretVolumes`; push is enabled in dev (`NOTIFICATIONS_PUSH_ENABLED`, `FCM_PROJECT_ID`, HTTPS egress to Google APIs) and stays off in prod until its Firebase project exists.
- Media read SAS: `MEDIA_READ_SAS_WINDOW` in `values.yaml`; dev points `AZURE_STORAGE_ACCOUNT_URL` / `AZURE_STORAGE_CONTAINER` at the compose Azurite (`post-media-dev`, signed locally with the well-known key, no egress needed); prod uses `post-media` on the real account with AKS Workload Identity (`serviceAccount` annotation `azure.workload.identity/client-id`, pod label `azure.workload.identity/use`, HTTPS egress to Blob Storage and Entra ID). The identity needs Storage Blob Delegator on the account and Storage Blob Data Reader on the container. `infra/local/app/compose.yaml` sets the Azurite account and container like social-service.
- Native image: the `native-maven-plugin` excludes azure-core's `native-image.properties` (it would initialize Logback / SLF4J at build time) and adds `-H:+AddAllCharsets`, exactly as post-command-service.
