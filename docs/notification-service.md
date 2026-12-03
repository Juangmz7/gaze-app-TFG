# Notification Service

## Overview
In-app notification inbox and push delivery of the platform (Java 25, Spring Boot 4, GraalVM native image). It will consume the domain events of `social-service` (`x.user.events`) and `post-command-service` (`x.post.events`), keep its own read models of users and content in PostgreSQL, create notifications (follows, likes, comments, replies, shares, collab requests) and push them to the recipient's devices. It uses the same **Domain-Driven Design** / **Hexagonal Architecture** (Domain, Application, Infrastructure layers) as `post-command-service`.

Current state: the service skeleton only (task 67). It starts, exposes the Actuator health probes and has the shared kernel ready; it declares the exchanges it will use but no queues, tables or endpoints of its own yet.

## Domains
- **Shared** (present): transactional outbox (`OutboxRelay`, `ImmediateOutboxSender`, `OutboxDestinationResolver`, `EventPublisher`), processed events (`ProcessedEventsRepository.insertIfAbsent`), RabbitMQ configuration (listener retry/DLQ policy, publisher confirms and returns, `__TypeId__` mapping), OAuth2 resource server security and the shared `ApiErrorResponse`, ShedLock, OpenTelemetry and the native-image runtime hints.
- **Notification**, **Device**, **Push**, **User**, **Content** (next tasks): the inbox, device tokens, push delivery and the read models used to resolve recipients.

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
| prod: `POSTGRES_HOST`, `POSTGRES_PORT`, `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | required | Datasource (`application-prod.yaml`, `ddl-auto: validate`). |
| prod: `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD` | required (port `5672`) | Broker. |
| prod: `OTEL_EXPORTER_OTLP_ENDPOINT`, `OTEL_SAMPLING_PROBABILITY` | required, `0.1` | OTLP HTTP export of traces, metrics and logs. |

## Schema
`src/main/resources/db/schema/notification-service-prod.sql`: idempotent script applied before each prod deployment (prod validates the entities against it). Part 1 is the final shape (`CREATE ... IF NOT EXISTS`): `processed_events` (+ `idx_processed_events_correlation_id`), `outbox_event` (+ partial `idx_outbox_event_unfinished`) and `shedlock`, the same definitions as post-command-service. Part 2 holds the tracked migrations of later changes. `NotificationProductionSchemaValidationIT` applies it twice to an empty PostgreSQL and boots Hibernate with `validate`.

## Deployment
- Docker: `Dockerfile` (GraalVM native image, multi-stage, non-root, `/app/notification-service`).
- CI: `.github/workflows/notification-service-ci.yml` (tests on every push and PR, native build on PRs, push of `docker.io/juangmz7/notification-service` on `main`).
- Kubernetes: `infra/k8s/services/notification-service/values{,-dev,-prod}.yaml`, routed at `/api/notifications`.
