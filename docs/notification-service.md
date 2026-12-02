# Notification Service

## Overview
In-app notification inbox and push delivery of the platform (Java 25, Spring Boot 4, GraalVM native image). It consumes the domain events of `social-service` (`x.user.events`) and `post-command-service` (`x.post.events`), keeps its own read models of users and content in PostgreSQL, creates notifications (follows, likes, comments, replies, shares, collab requests) and delivers each one as a push notification to the recipient's registered devices through a provider-agnostic port (no push provider is integrated yet). It uses the same **Domain-Driven Design** / **Hexagonal Architecture** (Domain, Application, Infrastructure layers) as `post-command-service`.

Current state (task 69): the inbox is filled from domain events; devices register their push tokens (`PUT`/`DELETE /api/notifications/devices`) and every new notification is queued as one push delivery per active device. The push provider is not chosen yet: with `notifications.push.enabled=false` (the default) nothing leaves the service and deliveries are closed as `SKIPPED`. Listing and marking as read come later.

## Domains
- **Shared** (present): transactional outbox (`OutboxRelay`, `ImmediateOutboxSender`, `OutboxDestinationResolver`, `EventPublisher`), processed events (`ProcessedEventsRepository.insertIfAbsent`), RabbitMQ configuration (listener retry/DLQ policy, publisher confirms and returns, `__TypeId__` mapping), OAuth2 resource server security and the shared `ApiErrorResponse`, ShedLock, OpenTelemetry and the native-image runtime hints.
- **Notification** (present): the `Notification` aggregate (one factory per type), `CreateNotificationUseCase` / `RemoveNotificationsUseCase`, one use case per source event that resolves the recipient, and the three RabbitMQ listeners.
- **User** (present): read model of users (username, bare picture URL, account status) and blocks.
- **Content** (present): read model of posts (owner, caption, cover thumbnail), comments (post, author, replied comment, 100-character preview) and collabs (owner, title, status).
- **Device** (present): push tokens of each user (`user_devices`), register / unregister endpoints, deactivation of tokens the provider rejects.
- **Push** (present): the `PushNotificationSender` port, `DisabledPushNotificationSender`, the `push_deliveries` queue (immediate and scheduled dispatchers, retries, retention) and the message renderer.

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
Authenticated with the Keycloak JWT; the user is always the token's subject. Any other `/api/notifications` path still answers 404 (401 without a token).

| Method and path | Body | Answer |
|---|---|---|
| `PUT /api/notifications/devices` | `{"token": "<push token>", "platform": "IOS" \| "ANDROID"}` | `200 {"deviceId": "<uuid>"}`. Idempotent: the same token always keeps its `deviceId`. A token registered by another user moves to the caller (shared phone, re-login) and becomes active again. |
| `DELETE /api/notifications/devices` | `{"token": "<push token>"}` | `204`, also when the caller has no device with that token (another user's device is never touched). Call it on logout. |

Errors use the shared body (`errorCode`): `400 invalid_device_token` when the token is missing, blank, longer than 2048 characters, contains whitespace or anything other than visible ASCII; `400 VALIDATION_ERROR` when `platform` is missing or unknown; `401 INVALID_JWT` without a valid token. The token is opaque (the service never parses it) and is never logged in full.

## Push delivery
Each notification created from an event is queued as one `push_deliveries` row per **active** device of the recipient, in the same transaction as the notification (a crash cannot lose them; a recipient without devices gets the notification and no delivery). After commit the immediate dispatcher sends them on the application task executor; the scheduled dispatcher (every `notifications.push.dispatcher.fixed-delay-ms`) sends whatever is left: retries that became due, deliveries whose process stopped before sending, and `PROCESSING` rows whose lease (`lock-timeout`) expired. Claims use `FOR UPDATE SKIP LOCKED`, so several instances never send the same delivery. The provider is never called inside a database transaction or on a RabbitMQ listener thread.

Right before sending, the dispatcher re-reads the delivery: if the notification was deleted (undo, block, deleted content) or the device was unregistered, deactivated or registered by another user, the delivery is closed as `SKIPPED` without sending. Outcomes of the provider port (`PushSendResult`):

| Result | Delivery |
|---|---|
| `SENT` | `SENT` (`sent_at`) |
| `RETRYABLE_FAILURE` (or the sender throws) | back to `PENDING` with `next_attempt_at` = now + `initial-backoff` doubled per attempt (max `max-backoff`); `FAILED` after `max-attempts` |
| `INVALID_TOKEN` | `FAILED` and the device is deactivated (no later notification is queued for it until it registers again) |
| `PERMANENT_FAILURE` | `FAILED` |
| `SKIPPED` (disabled sender) | `SKIPPED` |

`SENT`, `FAILED` and `SKIPPED` rows older than `notifications.push.retention.period` are deleted by a daily ShedLock job.

**Payload for the mobile app** (what a provider adapter will deliver; the provider and the app's push library are not chosen yet):

| Field | Content |
|---|---|
| title | `New follower`, `New like` (post or comment), `New comment`, `New reply`, `New repost`, `Collaboration request`, `Request accepted`, `Request declined` |
| body | `{actor} started following you`, `{actor} liked your post`, `{actor} commented: {preview}`, `{actor} replied to your comment: {preview}`, `{actor} liked your comment: {preview}`, `{actor} reposted your post`, `{actor} wants to join {collabTitle}`, `{actor} accepted your request to join {collabTitle}`, `{actor} declined your request to join {collabTitle}`. `{actor}` is the current username (`Someone` if unknown); previews and titles are cut at 100 characters with `…`; without a preview the text ends after the verb (`{actor} commented on your post`). |
| badge | the recipient's unread notification count |
| collapse / thread key | `post:{postId}` (likes, comments, replies, comment likes, reposts), `collab:{collabId}` (collab requests and answers), `user:{actorId}` (follows): the device groups pushes about the same target |
| data | `notificationId`, `type` (the notification type), `actorId`, and only those present of `postId`, `commentId`, `collabId` (all strings), for the deep link |
| time to live | `notifications.push.ttl` |

The payload never carries emails, picture URLs or signed URLs.

## Consumed events
| Queue | Exchange | Routing keys |
|---|---|---|
| `q.notification-service.user.fast` | `x.user.events` | `rk.user.registered`, `rk.user.updated`, `rk.user.block.created`, `rk.user.follow.created` |
| `q.notification-service.user.slow` | `x.user.events` | `rk.user.deleted`, `rk.user.block.deleted`, `rk.user.follow.deleted` |
| `q.notification-service.post` | `x.post.events` | `rk.post.created`, `.updated`, `.deleted`; `rk.post.like.created`/`.deleted`; `rk.post.comment.created`/`.updated`/`.deleted`; `rk.post.comment.like.created`/`.deleted`; `rk.post.share.created`/`.deleted`; `rk.post.collab.opened.post-created`/`.existing-post`, `rk.post.collab.closed`, `rk.post.collab.deleted`; `rk.post.collab.request.created`/`.accepted`/`.declined`/`.deleted` |

Each queue has its DLQ (`<queue>.dlq`). An invalid message (missing field, malformed JSON, unknown `__TypeId__`) goes to the DLQ without side effects; an event about a post, comment or collab that is not projected yet is retried (2 retries) and then dead-lettered. The consumer classes keep the producers' simple class names (`__TypeId__`). `CommentUpdatedEvent` has no envelope: its id and correlation id are the AMQP message id and correlation id.

## Key Design Choices
1. **Copy of post-command-service's mechanisms**: the shared kernel is the same code, renamed to `com.app.notificationservice`, so both services behave the same (outbox, idempotency, retries, security, observability).
2. **Event-Driven**: every published event goes through the outbox (`x.notification.events`); every consumed event is deduplicated by its message id in `processed_events`.
3. **Local read models**: recipients are resolved from this service's own PostgreSQL projections, never by calling another service.
4. **Native image**: built with GraalVM like post-command-service; keys that decide which beans exist live in `application.yaml`.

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
| `notifications.push.enabled` | `false` | No push provider yet: `false` closes every delivery as `SKIPPED` (no provider call, no provider configuration). Must stay in `application.yaml` (it decides which sender bean exists in the native image). |
| `notifications.push.ttl` | `PT24H` | Time-to-live handed to the provider. |
| `notifications.push.dispatcher.fixed-delay-ms` / `initial-delay-ms` | `10000` / `10000` | Scheduled (recovery) dispatcher. |
| `notifications.push.dispatcher.batch-size` | `100` | Deliveries claimed per scheduled run (and per notification on the immediate path). |
| `notifications.push.dispatcher.max-attempts` | `5` | Attempts before a retryable failure becomes `FAILED`. |
| `notifications.push.dispatcher.lock-timeout` | `PT60S` | Lease of a claimed delivery; an expired `PROCESSING` row is reclaimed. |
| `notifications.push.dispatcher.initial-backoff` / `max-backoff` | `PT30S` / `PT30M` | Exponential back-off between attempts. |
| `notifications.push.retention.cron` / `period` | `0 30 3 * * *` / `P7D` | Deletion of finished deliveries (ShedLock `pushDeliveryRetentionJob`, `lock-at-most-for` `PT55M`, `lock-at-least-for` `PT5M`, `batch-size` `1000`, `max-batches-per-run` `50`). |
| `rabbitmq.exchange.user.events` / `post.events` / `notification.events` | `x.user.events` / `x.post.events` / `x.notification.events` | Exchanges declared (each with its `.dlx`). |
| `rabbitmq.queue.user.fast` / `user.slow` / `post` | `q.notification-service.user.fast` / `.user.slow` / `.post` | Consumed queues (see "Consumed events"). |
| `rabbitmq.rk.user.*` / `rabbitmq.rk.post.*` | the producers' routing keys | Bindings of the consumed queues. |
| prod: `POSTGRES_HOST`, `POSTGRES_PORT`, `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | required | Datasource (`application-prod.yaml`, `ddl-auto: validate`). |
| prod: `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD` | required (port `5672`) | Broker. |
| prod: `OTEL_EXPORTER_OTLP_ENDPOINT`, `OTEL_SAMPLING_PROBABILITY` | required, `0.1` | OTLP HTTP export of traces, metrics and logs. |

## Schema
`src/main/resources/db/schema/notification-service-prod.sql`: idempotent script applied before each prod deployment (prod validates the entities against it). Part 1 is the final shape (`CREATE ... IF NOT EXISTS`): `processed_events` (+ `idx_processed_events_correlation_id`), `outbox_event` (+ partial `idx_outbox_event_unfinished`) and `shedlock`, the same definitions as post-command-service; `notifications` (unique keys above, `idx_notifications_recipient_created_at_id`, partial `idx_notifications_recipient_unread`, indexes on `post_id`, `comment_id`, `collab_id`, `actor_id`); the read models `users`, `blocks`, `posts`, `comments` (+ `idx_comments_reply_to`) and `collabs`; `user_devices` (`uk_user_devices_token`, `idx_user_devices_user_id`) and `push_deliveries` (`uk_push_deliveries_notification_device`, partial `idx_push_deliveries_unfinished` on `next_attempt_at`, `idx_push_deliveries_created_at`), with no foreign keys between them. Read-model upserts never go backwards (`last_event_at`) and content deletions are soft. Part 2 holds the tracked migrations of later changes. `NotificationProductionSchemaValidationIT` applies it twice to an empty PostgreSQL and boots Hibernate with `validate`.

## Deployment
- Docker: `Dockerfile` (GraalVM native image, multi-stage, non-root, `/app/notification-service`).
- CI: `.github/workflows/notification-service-ci.yml` (tests on every push and PR, native build on PRs, push of `docker.io/juangmz7/notification-service` on `main`).
- Kubernetes: `infra/k8s/services/notification-service/values{,-dev,-prod}.yaml`, routed at `/api/notifications`.
