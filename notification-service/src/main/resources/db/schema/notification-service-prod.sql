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

-- --- Notifications (one row per action: source of truth for undo and dedup) ---
-- Ids only: usernames, captions, previews and titles are joined from the read
-- models when a notification is rendered. post_id / comment_id / collab_id are
-- set by type. dedup_key = type + actor + targets, so the same action on the
-- same target never notifies the same recipient twice. group_id = the inbox item
-- (notification_groups) it is aggregated into, set in the inserting transaction;
-- the read state lives on the group. Its index is created in part 2 (Task 71),
-- after the column exists on older databases.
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
    group_id UUID,
    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT uk_notifications_source_event_recipient UNIQUE (source_event_id, recipient_id),
    CONSTRAINT uk_notifications_recipient_dedup_key UNIQUE (recipient_id, dedup_key)
);

-- Per-action keyset (created_at, id)
CREATE INDEX IF NOT EXISTS idx_notifications_recipient_created_at_id
    ON notifications (recipient_id, created_at DESC, id DESC);

-- Set-based cleanups (post / comment / collab deleted, user deleted, block created)
CREATE INDEX IF NOT EXISTS idx_notifications_post_id
    ON notifications (post_id);

CREATE INDEX IF NOT EXISTS idx_notifications_comment_id
    ON notifications (comment_id);

CREATE INDEX IF NOT EXISTS idx_notifications_collab_id
    ON notifications (collab_id);

CREATE INDEX IF NOT EXISTS idx_notifications_actor_id
    ON notifications (actor_id);

-- --- Notification groups (the inbox projection) ---
-- One inbox item per (recipient, type, group key): "alice and 3 others liked
-- your post". group_key: post:{postId} (POST_LIKE, POST_COMMENT, POST_SHARE),
-- comment:{repliedCommentId} (COMMENT_REPLY), comment:{commentId} (COMMENT_LIKE),
-- day:{UTC date} (FOLLOW), notification:{notificationId} (collab types, never
-- grouped). Everything but the key is recomputed from the group's notifications
-- in the same transaction: the latest one (created_at, id) gives latest_* and the
-- targets (comment_id = latest comment), actor_count = distinct actors still
-- present, last_activity_at = newest created_at. read_at NULL = unread; a new
-- activity reopens the item, an undo keeps its read state. last_pushed_at = when
-- a push of the item was last accepted by the provider (push cooldown); its
-- column is added in part 2 (Task 74) on databases that predate it.
CREATE TABLE IF NOT EXISTS notification_groups (
    id UUID NOT NULL,
    recipient_id UUID NOT NULL,
    type VARCHAR(32) NOT NULL,
    category VARCHAR(32) NOT NULL,
    group_key VARCHAR(100) NOT NULL,
    post_id UUID,
    comment_id UUID,
    collab_id UUID,
    latest_notification_id UUID NOT NULL,
    latest_actor_id UUID NOT NULL,
    actor_count INTEGER NOT NULL,
    last_activity_at TIMESTAMP WITH TIME ZONE NOT NULL,
    read_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_pushed_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT pk_notification_groups PRIMARY KEY (id),
    CONSTRAINT uk_notification_groups_recipient_type_group_key UNIQUE (recipient_id, type, group_key)
);

-- Inbox page (keyset on last_activity_at, id)
CREATE INDEX IF NOT EXISTS idx_notification_groups_recipient_last_activity_at_id
    ON notification_groups (recipient_id, last_activity_at DESC, id DESC);

-- Inbox page filtered by category (likes, comments, collaborations, other)
CREATE INDEX IF NOT EXISTS idx_notification_groups_recipient_category_last_activity_at_id
    ON notification_groups (recipient_id, category, last_activity_at DESC, id DESC);

-- Unread count (push badge)
CREATE INDEX IF NOT EXISTS idx_notification_groups_recipient_unread
    ON notification_groups (recipient_id)
    WHERE read_at IS NULL;

-- --- Devices (push tokens) ---
-- A token belongs to one user at a time: registering a known token moves it to
-- the caller (INSERT ... ON CONFLICT (token) DO UPDATE). active = false once the
-- push provider rejected the token. Tokens are at most 2048 visible ASCII
-- characters: a B-tree entry cannot exceed about 2700 bytes.
CREATE TABLE IF NOT EXISTS user_devices (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    token VARCHAR(2048) NOT NULL,
    platform VARCHAR(16) NOT NULL,
    active BOOLEAN NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_seen_at TIMESTAMP WITH TIME ZONE NOT NULL,
    deactivated_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT pk_user_devices PRIMARY KEY (id),
    CONSTRAINT uk_user_devices_token UNIQUE (token)
);

-- Active devices of a recipient (enqueue of push deliveries)
CREATE INDEX IF NOT EXISTS idx_user_devices_user_id
    ON user_devices (user_id);

-- --- Push deliveries ---
-- One row per push of an inbox item (notification_groups) to a device, written
-- in the transaction that adds the activity and claimed like outbox_event:
-- PENDING -> PROCESSING -> SENT, back to PENDING with a later next_attempt_at
-- (retryable failure), FAILED or SKIPPED. A burst coalesces into the single
-- PENDING row of each (group, device) (uk_push_deliveries_group_device_pending):
-- first_pending_at = when that pending burst started (the max-wait cap counts
-- from it), next_attempt_at = when it is due; an earlier row of the same pair may
-- still be PROCESSING or finished. Its indexes on group_id are created in part 2
-- (Task 74), after the column exists on older databases.
-- No foreign keys: the group (every activity undone) or the device may be
-- deleted first; the dispatcher then closes the delivery as SKIPPED.
CREATE TABLE IF NOT EXISTS push_deliveries (
    id UUID NOT NULL,
    group_id UUID NOT NULL,
    device_id UUID NOT NULL,
    status VARCHAR(16) NOT NULL,
    attempts INTEGER NOT NULL,
    last_error TEXT,
    locked_at TIMESTAMP WITH TIME ZONE,
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,
    first_pending_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    sent_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT pk_push_deliveries PRIMARY KEY (id)
);

-- The dispatchers only ever scan unfinished rows, by due time
CREATE INDEX IF NOT EXISTS idx_push_deliveries_unfinished
    ON push_deliveries (next_attempt_at)
    WHERE status IN ('PENDING', 'PROCESSING');

-- Retention of finished deliveries
CREATE INDEX IF NOT EXISTS idx_push_deliveries_created_at
    ON push_deliveries (created_at);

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

-- --- Task 71: inbox grouping (notification_groups) ---
-- notifications gets group_id; the notifications of databases that predate it
-- are backfilled into their groups (keys as in the domain's GroupKey; a row whose
-- key cannot be derived, e.g. a reply whose comment row is unknown, stays
-- ungrouped as notification:{id}), the groups are
-- recomputed from their notifications and inherit the read state (read only when
-- every notification was read, at the latest read_at). Then the per-notification
-- read state is dropped. Re-running it is a no-op: the backfill only touches
-- notifications without group_id.
ALTER TABLE notifications
    ADD COLUMN IF NOT EXISTS group_id UUID;

-- Recompute of a group, removal of the groups of deleted notifications
CREATE INDEX IF NOT EXISTS idx_notifications_group_id
    ON notifications (group_id);

DO $$
DECLARE
    backfilled_groups UUID[];
BEGIN
    IF NOT EXISTS (SELECT 1 FROM notifications WHERE group_id IS NULL) THEN
        RETURN;
    END IF;

    CREATE TEMPORARY TABLE task71_notification_group_keys ON COMMIT DROP AS
    SELECT notification.id,
           notification.recipient_id,
           notification.type,
           COALESCE(CASE
                        WHEN notification.type IN ('POST_LIKE', 'POST_COMMENT', 'POST_SHARE')
                            THEN 'post:' || notification.post_id
                        WHEN notification.type = 'COMMENT_REPLY'
                            THEN 'comment:' || reply.reply_to
                        WHEN notification.type = 'COMMENT_LIKE'
                            THEN 'comment:' || notification.comment_id
                        WHEN notification.type = 'FOLLOW'
                            THEN 'day:' || to_char(notification.created_at AT TIME ZONE 'UTC', 'YYYY-MM-DD')
                    END,
                    'notification:' || notification.id) AS group_key
      FROM notifications notification
      LEFT JOIN comments reply
             ON reply.comment_id = notification.comment_id AND notification.type = 'COMMENT_REPLY'
     WHERE notification.group_id IS NULL;

    INSERT INTO notification_groups (id, recipient_id, type, category, group_key, post_id, comment_id,
                                     collab_id, latest_notification_id, latest_actor_id, actor_count,
                                     last_activity_at, read_at, created_at)
    SELECT DISTINCT ON (keyed.recipient_id, keyed.type, keyed.group_key)
           gen_random_uuid(),
           keyed.recipient_id,
           keyed.type,
           CASE
               WHEN keyed.type IN ('POST_LIKE', 'COMMENT_LIKE') THEN 'LIKES'
               WHEN keyed.type IN ('POST_COMMENT', 'COMMENT_REPLY') THEN 'COMMENTS'
               WHEN keyed.type IN ('COLLAB_REQUEST', 'COLLAB_REQUEST_ACCEPTED', 'COLLAB_REQUEST_DECLINED')
                   THEN 'COLLABORATIONS'
               ELSE 'OTHER'
           END,
           keyed.group_key,
           notification.post_id,
           notification.comment_id,
           notification.collab_id,
           notification.id,
           notification.actor_id,
           1,
           notification.created_at,
           NULL,
           now()
      FROM task71_notification_group_keys keyed
      JOIN notifications notification ON notification.id = keyed.id
     ORDER BY keyed.recipient_id, keyed.type, keyed.group_key, notification.created_at DESC, notification.id DESC
    ON CONFLICT (recipient_id, type, group_key) DO NOTHING;

    WITH linked AS (
        UPDATE notifications notification
           SET group_id = grp.id
          FROM task71_notification_group_keys keyed
          JOIN notification_groups grp
            ON grp.recipient_id = keyed.recipient_id AND grp.type = keyed.type AND grp.group_key = keyed.group_key
         WHERE notification.id = keyed.id
        RETURNING notification.group_id
    )
    SELECT array_agg(DISTINCT group_id) INTO backfilled_groups FROM linked;

    UPDATE notification_groups grp
       SET latest_notification_id = latest.id,
           latest_actor_id = latest.actor_id,
           post_id = latest.post_id,
           comment_id = latest.comment_id,
           collab_id = latest.collab_id,
           actor_count = activity.actor_count,
           last_activity_at = activity.last_activity_at
      FROM (SELECT DISTINCT ON (member.group_id)
                   member.group_id, member.id, member.actor_id, member.post_id, member.comment_id, member.collab_id
              FROM notifications member
             WHERE member.group_id = ANY(backfilled_groups)
             ORDER BY member.group_id, member.created_at DESC, member.id DESC) latest
      JOIN (SELECT member.group_id,
                   COUNT(DISTINCT member.actor_id) AS actor_count,
                   MAX(member.created_at) AS last_activity_at
              FROM notifications member
             WHERE member.group_id = ANY(backfilled_groups)
             GROUP BY member.group_id) activity ON activity.group_id = latest.group_id
     WHERE grp.id = latest.group_id;

    IF EXISTS (SELECT 1 FROM information_schema.columns
                WHERE table_schema = current_schema()
                  AND table_name = 'notifications'
                  AND column_name = 'read_at') THEN
        UPDATE notification_groups grp
           SET read_at = CASE WHEN read_state.unread > 0 THEN NULL ELSE read_state.last_read_at END
          FROM (SELECT member.group_id,
                       COUNT(*) FILTER (WHERE member.read_at IS NULL) AS unread,
                       MAX(member.read_at) AS last_read_at
                  FROM notifications member
                 WHERE member.group_id = ANY(backfilled_groups)
                 GROUP BY member.group_id) read_state
         WHERE grp.id = read_state.group_id;
    END IF;

    DROP TABLE task71_notification_group_keys;
END $$;

DROP INDEX IF EXISTS idx_notifications_recipient_unread;

ALTER TABLE notifications
    DROP COLUMN IF EXISTS read_at;

-- --- Task 74: grouped and debounced push ---
-- push_deliveries refers to the inbox item (group_id) instead of the
-- notification, with first_pending_at, and one PENDING row per (group, device);
-- notification_groups gets last_pushed_at. Rows of the task 69 shape
-- (notification_id) are migrated while that column exists:
--   1. last_pushed_at of each group = its newest SENT delivery (keeps the
--      cooldown across the deploy);
--   2. finished rows (SENT, FAILED, SKIPPED) are deleted: only the retention job
--      reads them, and they cannot all be mapped (their notification may be gone);
--   3. unfinished rows get the group of their notification and
--      first_pending_at = created_at; rows whose notification is gone are
--      deleted (the dispatcher would skip them);
--   4. several PENDING rows of the same group and device (one per notification
--      before) are coalesced into the one due first, which keeps the earliest
--      first_pending_at;
--   5. the old unique constraint and notification_id are dropped.
-- Re-running it is a no-op: the block returns when notification_id is gone.
ALTER TABLE notification_groups
    ADD COLUMN IF NOT EXISTS last_pushed_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE push_deliveries
    ADD COLUMN IF NOT EXISTS group_id UUID;

ALTER TABLE push_deliveries
    ADD COLUMN IF NOT EXISTS first_pending_at TIMESTAMP WITH TIME ZONE;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                    WHERE table_schema = current_schema()
                      AND table_name = 'push_deliveries'
                      AND column_name = 'notification_id') THEN
        RETURN;
    END IF;

    UPDATE notification_groups grp
       SET last_pushed_at = sent.last_sent_at
      FROM (SELECT notification.group_id, MAX(delivery.sent_at) AS last_sent_at
              FROM push_deliveries delivery
              JOIN notifications notification ON notification.id = delivery.notification_id
             WHERE delivery.status = 'SENT'
               AND delivery.sent_at IS NOT NULL
               AND notification.group_id IS NOT NULL
             GROUP BY notification.group_id) sent
     WHERE grp.id = sent.group_id
       AND (grp.last_pushed_at IS NULL OR grp.last_pushed_at < sent.last_sent_at);

    DELETE FROM push_deliveries
     WHERE status IN ('SENT', 'FAILED', 'SKIPPED');

    UPDATE push_deliveries delivery
       SET group_id = notification.group_id,
           first_pending_at = COALESCE(delivery.first_pending_at, delivery.created_at)
      FROM notifications notification
     WHERE notification.id = delivery.notification_id
       AND delivery.group_id IS NULL;

    DELETE FROM push_deliveries
     WHERE group_id IS NULL;

    WITH ranked AS (
        SELECT delivery.id,
               ROW_NUMBER() OVER (PARTITION BY delivery.group_id, delivery.device_id
                                  ORDER BY delivery.next_attempt_at, delivery.created_at, delivery.id) AS position,
               MIN(delivery.first_pending_at) OVER (PARTITION BY delivery.group_id, delivery.device_id)
                   AS burst_started_at
          FROM push_deliveries delivery
         WHERE delivery.status = 'PENDING'
    ),
    kept AS (
        UPDATE push_deliveries delivery
           SET first_pending_at = ranked.burst_started_at
          FROM ranked
         WHERE delivery.id = ranked.id AND ranked.position = 1
        RETURNING delivery.id
    )
    DELETE FROM push_deliveries delivery
     USING ranked
     WHERE delivery.id = ranked.id AND ranked.position > 1;

    ALTER TABLE push_deliveries
        DROP CONSTRAINT IF EXISTS uk_push_deliveries_notification_device;

    ALTER TABLE push_deliveries
        DROP COLUMN notification_id;
END $$;

ALTER TABLE push_deliveries
    ALTER COLUMN group_id SET NOT NULL;

ALTER TABLE push_deliveries
    ALTER COLUMN first_pending_at SET NOT NULL;

-- A burst coalesces into one PENDING row per group and device (a safety net:
-- scheduling runs under the group lock and does not rely on it); earlier rows
-- of the pair may be PROCESSING or finished
CREATE UNIQUE INDEX IF NOT EXISTS uk_push_deliveries_group_device_pending
    ON push_deliveries (group_id, device_id)
    WHERE status = 'PENDING';

-- Push state of a group (pending / in-flight deliveries) and the immediate claim
CREATE INDEX IF NOT EXISTS idx_push_deliveries_group_unfinished
    ON push_deliveries (group_id)
    WHERE status IN ('PENDING', 'PROCESSING');
