# Notification Service

## Overview
In-app notification inbox and push delivery of the platform (Java 25, Spring Boot 4, GraalVM native image). It consumes the domain events of `social-service` (`x.user.events`) and `post-command-service` (`x.post.events`), keeps its own read models of users and content in PostgreSQL and creates notifications (follows, likes, comments, replies, shares, collab requests); pushing them to the recipient's devices comes next. It uses the same **Domain-Driven Design** / **Hexagonal Architecture** (Domain, Application, Infrastructure layers) as `post-command-service`.

Current state (task 68): the inbox is filled from domain events (no REST endpoint yet: listing and marking as read come later; no push yet).

## Domains
- **Shared** (present): transactional outbox (`OutboxRelay`, `ImmediateOutboxSender`, `OutboxDestinationResolver`, `EventPublisher`), processed events (`ProcessedEventsRepository.insertIfAbsent`), RabbitMQ configuration (listener retry/DLQ policy, publisher confirms and returns, `__TypeId__` mapping), OAuth2 resource server security and the shared `ApiErrorResponse`, ShedLock, OpenTelemetry and the native-image runtime hints.
- **Notification** (present): the `Notification` aggregate (one factory per type), `CreateNotificationUseCase` / `RemoveNotificationsUseCase`, one use case per source event that resolves the recipient, and the three RabbitMQ listeners.
- **User** (present): read model of users (username, bare picture URL, account status) and blocks.
- **Content** (present): read model of posts (owner, caption, cover thumbnail), comments (post, author, replied comment, 100-character preview) and collabs (owner, title, status).
- **Device**, **Push** (next tasks): device tokens and push delivery.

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
| `notifications.push.enabled` | `false` | No push provider yet. |
| `rabbitmq.exchange.user.events` / `post.events` / `notification.events` | `x.user.events` / `x.post.events` / `x.notification.events` | Exchanges declared (each with its `.dlx`). |
| `rabbitmq.queue.user.fast` / `user.slow` / `post` | `q.notification-service.user.fast` / `.user.slow` / `.post` | Consumed queues (see "Consumed events"). |
| `rabbitmq.rk.user.*` / `rabbitmq.rk.post.*` | the producers' routing keys | Bindings of the consumed queues. |
| prod: `POSTGRES_HOST`, `POSTGRES_PORT`, `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | required | Datasource (`application-prod.yaml`, `ddl-auto: validate`). |
| prod: `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD` | required (port `5672`) | Broker. |
| prod: `OTEL_EXPORTER_OTLP_ENDPOINT`, `OTEL_SAMPLING_PROBABILITY` | required, `0.1` | OTLP HTTP export of traces, metrics and logs. |

## Schema
`src/main/resources/db/schema/notification-service-prod.sql`: idempotent script applied before each prod deployment (prod validates the entities against it). Part 1 is the final shape (`CREATE ... IF NOT EXISTS`): `processed_events` (+ `idx_processed_events_correlation_id`), `outbox_event` (+ partial `idx_outbox_event_unfinished`) and `shedlock`, the same definitions as post-command-service; `notifications` (unique keys above, `idx_notifications_recipient_created_at_id`, partial `idx_notifications_recipient_unread`, indexes on `post_id`, `comment_id`, `collab_id`, `actor_id`); the read models `users`, `blocks`, `posts`, `comments` (+ `idx_comments_reply_to`) and `collabs`, with no foreign keys between them. Read-model upserts never go backwards (`last_event_at`) and content deletions are soft. Part 2 holds the tracked migrations of later changes. `NotificationProductionSchemaValidationIT` applies it twice to an empty PostgreSQL and boots Hibernate with `validate`.

## Deployment
- Docker: `Dockerfile` (GraalVM native image, multi-stage, non-root, `/app/notification-service`).
- CI: `.github/workflows/notification-service-ci.yml` (tests on every push and PR, native build on PRs, push of `docker.io/juangmz7/notification-service` on `main`).
- Kubernetes: `infra/k8s/services/notification-service/values{,-dev,-prod}.yaml`, routed at `/api/notifications`.
