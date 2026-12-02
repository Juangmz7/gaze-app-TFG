# Infrastructure (Docker Compose) Documentation

## What it does
The `infra/local` directory contains the foundational Docker Compose stack (local development only; Keycloak and the containerized microservices live in `infra/local/app/compose.yaml`) required to run the backing services for the microservice architecture. It defines and orchestrates the databases and the message broker.

## Packages used
- **PostgreSQL (`postgres:16-alpine`):** A lightweight, relational database serving as the persistence layer for Keycloak and for the Spring services (`social_postgres`, `post_command_postgres`, `notification_postgres` on host port `5437`).
- **Keycloak (`./keycloak/Dockerfile`, service in `app/compose.yaml`):** Custom build of Keycloak that includes RabbitMQ event publishing capabilities.
- **RabbitMQ (`rabbitmq:4.3-management-alpine`):** The message broker for asynchronous communication.
- **RabbitMQ Init (`./rabbitmq/Dockerfile`):** A Python-based utility container that connects to RabbitMQ on startup and configures default exchanges.
- **MongoDB (`mongo:7`):** Read-model store of `post-query-service`, run as a single-node replica set (`rs0`, no auth, published on `127.0.0.1` only) because its transactional outbox needs multi-document transactions. The healthcheck initiates the replica set on first start. Connect with `mongodb://post_query_mongo:27017/post_query?replicaSet=rs0` from containers and `mongodb://localhost:27017/post_query?directConnection=true` from the host.

## Why
- **Reproducibility:** A single `compose.yaml` file allows any developer to spin up the entire foundational infrastructure with a single command (`docker compose up -d`), ensuring environment consistency.
- **Network Isolation:** All containers run within a dedicated custom bridge network (`infra_net`), allowing them to communicate internally by container name without exposing unnecessary ports to the host system.
- **Healthchecks and Dependencies:** The compose file utilizes Docker healthchecks (e.g., `pg_isready` for Postgres and `rabbitmq-diagnostics` for RabbitMQ). Services are orchestrated with `depends_on: condition: service_healthy` (e.g. `rabbitmq-init` waits for RabbitMQ). Keycloak lives in `app/compose.yaml`, where `depends_on` cannot reach these services, so it uses `restart: unless-stopped` and retries until PostgreSQL is ready and the RabbitMQ exchanges have been initialized.
