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

-- --- Notifications (in-app inbox) ---
-- Ids only: usernames, captions, previews and titles are joined from the read
-- models when a notification is rendered. post_id / comment_id / collab_id are
-- set by type; read_at NULL = unread. dedup_key = type + actor + targets, so the
-- same action on the same target never notifies the same recipient twice.
-- No foreign keys towards the read models: projections arrive out of order.
CREATE TABLE IF NOT EXISTS notifications (
    id UUID NOT NULL,
    recipient_id UUID NOT NULL,
    actor_id UUID NOT NULL,
    type VARCHAR(32) NOT NULL,
    post_id UUID,
    comment_id UUID,
    collab_id UUID,
    dedup_key VARCHAR(200) NOT NULL,
    source_event_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    read_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT uk_notifications_source_event_recipient UNIQUE (source_event_id, recipient_id),
    CONSTRAINT uk_notifications_recipient_dedup_key UNIQUE (recipient_id, dedup_key)
);

-- Inbox page (keyset on created_at, id)
CREATE INDEX IF NOT EXISTS idx_notifications_recipient_created_at_id
    ON notifications (recipient_id, created_at DESC, id DESC);

-- Unread count
CREATE INDEX IF NOT EXISTS idx_notifications_recipient_unread
    ON notifications (recipient_id)
    WHERE read_at IS NULL;

-- Set-based cleanups (post / comment / collab deleted, user deleted, block created)
CREATE INDEX IF NOT EXISTS idx_notifications_post_id
    ON notifications (post_id);

CREATE INDEX IF NOT EXISTS idx_notifications_comment_id
    ON notifications (comment_id);

CREATE INDEX IF NOT EXISTS idx_notifications_collab_id
    ON notifications (collab_id);

CREATE INDEX IF NOT EXISTS idx_notifications_actor_id
    ON notifications (actor_id);

-- --- Read model: users and blocks (x.user.events) ---
-- picture_url is the bare blob URL (never signed). A deleted user stays as a
-- DELETED tombstone. last_event_at = occurredAt of the last applied event: an
-- older event never overwrites newer state.
CREATE TABLE IF NOT EXISTS users (
    user_id UUID NOT NULL,
    username VARCHAR(255),
    picture_url VARCHAR(2048),
    account_status VARCHAR(32) NOT NULL,
    last_event_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_users PRIMARY KEY (user_id)
);

CREATE TABLE IF NOT EXISTS blocks (
    blocker_id UUID NOT NULL,
    blocked_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_blocks PRIMARY KEY (blocker_id, blocked_id)
);

-- --- Read model: posts, comments, collabs (x.post.events) ---
-- Deletions are soft (deleted = true) so late events about deleted content are
-- recognised; last_event_at guards the upserts as in users.
CREATE TABLE IF NOT EXISTS posts (
    post_id UUID NOT NULL,
    owner_id UUID NOT NULL,
    caption TEXT,
    cover_thumbnail_url VARCHAR(2048),
    deleted BOOLEAN NOT NULL,
    last_event_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_posts PRIMARY KEY (post_id)
);

-- preview = first 100 characters of the content; last_event_at = updatedAt
-- (CommentUpdatedEvent has no occurredAt)
CREATE TABLE IF NOT EXISTS comments (
    comment_id UUID NOT NULL,
    post_id UUID NOT NULL,
    author_id UUID NOT NULL,
    reply_to UUID,
    preview VARCHAR(100),
    deleted BOOLEAN NOT NULL,
    last_event_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_comments PRIMARY KEY (comment_id)
);

-- Replies of a deleted comment (their COMMENT_REPLY notifications are removed)
CREATE INDEX IF NOT EXISTS idx_comments_reply_to
    ON comments (reply_to);

-- owner_id / title are NULL only for the tombstone of a collab deleted before
-- it was projected (CollabDeletedEvent carries neither)
CREATE TABLE IF NOT EXISTS collabs (
    collab_id UUID NOT NULL,
    owner_id UUID,
    title VARCHAR(255),
    status VARCHAR(32),
    deleted BOOLEAN NOT NULL,
    last_event_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_collabs PRIMARY KEY (collab_id)
);

-- ===== 2. Tracked migrations =====

-- None yet: the first schema change of an existing table adds its step here.
