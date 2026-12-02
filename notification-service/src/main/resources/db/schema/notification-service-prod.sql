-- notification-service schema (prod runs with ddl-auto=validate).
-- Idempotent: safe to run on an empty database and on one created by any
-- earlier version of this file (NotificationProductionSchemaValidationIT covers
-- the legacy shapes).
--   1. Final shape: CREATE ... IF NOT EXISTS for every table and index, so a
--      fresh database is complete after this part.
--   2. Tracked migrations for databases that predate a change: each step is a
--      no-op when the column/constraint/table is already in its final shape.

-- ===== 1. Final shape =====

-- --- Messaging ---
CREATE TABLE IF NOT EXISTS processed_events (
    id UUID NOT NULL,
    correlation_id UUID NOT NULL,
    event_type VARCHAR(255) NOT NULL,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_processed_events PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_processed_events_correlation_id
    ON processed_events (correlation_id);

-- Transactional outbox. exchange/routing_key are resolved at insert time;
-- status: PENDING -> PROCESSING -> PROCESSED, or FAILED after max attempts.
CREATE TABLE IF NOT EXISTS outbox_event (
    id UUID NOT NULL,
    correlation_id UUID NOT NULL,
    event_type VARCHAR(255) NOT NULL,
    exchange VARCHAR(255) NOT NULL,
    routing_key VARCHAR(255) NOT NULL,
    payload TEXT NOT NULL,
    status VARCHAR(255) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    last_error TEXT,
    locked_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    processed_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT pk_outbox_event PRIMARY KEY (id)
);

-- The relay only ever scans unfinished rows
CREATE INDEX IF NOT EXISTS idx_outbox_event_unfinished
    ON outbox_event (created_at)
    WHERE status IN ('PENDING', 'PROCESSING');

-- --- Scheduling ---
-- ShedLock: one row per scheduled job lock. Timestamps are UTC without time
-- zone, written and compared with the database clock (JdbcTemplateLockProvider usingDbTime).
CREATE TABLE IF NOT EXISTS shedlock (
    name VARCHAR(64) NOT NULL,
    lock_until TIMESTAMP NOT NULL,
    locked_at TIMESTAMP NOT NULL,
    locked_by VARCHAR(255) NOT NULL,
    CONSTRAINT pk_shedlock PRIMARY KEY (name)
);

-- ===== 2. Tracked migrations =====

-- None yet: the first schema change of an existing table adds its step here.
