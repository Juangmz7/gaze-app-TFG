package com.app.notificationservice.shared.testutil;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.notification.domain.enums.NotificationCategory;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.Notification;
import com.app.notificationservice.notification.domain.model.valueobj.ActorId;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.notification.domain.model.valueobj.SourceEventId;
import com.app.notificationservice.push.domain.enums.PushDeliveryStatus;

/**
 * Database setup and read-back shared by the integration tests (read models, notifications and their
 * groups, devices, pushes).
 */
public final class NotificationIntegrationSeeder {

    private final JdbcTemplate jdbcTemplate;

    public NotificationIntegrationSeeder(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    public void reset() {
        jdbcTemplate.execute("TRUNCATE TABLE notifications, notification_groups, users, blocks, posts, comments, "
                + "collabs, processed_events, user_devices, push_deliveries");
    }

    public void seedUser(UUID userId, String username, String accountStatus) {
        seedUser(userId, username, accountStatus, null);
    }

    /** A user with a (bare) profile picture URL, as social-service publishes it. */
    public void seedUser(UUID userId, String username, String accountStatus, String pictureUrl) {
        jdbcTemplate.update("""
                INSERT INTO users (user_id, username, picture_url, account_status, last_event_at)
                VALUES (?, ?, ?, ?, ?)
                """, Objects.requireNonNull(userId), username, pictureUrl, Objects.requireNonNull(accountStatus),
                Timestamp.from(Instant.parse("2026-01-01T00:00:00Z")));
    }

    public void seedBlock(UUID blockerId, UUID blockedId) {
        jdbcTemplate.update("INSERT INTO blocks (blocker_id, blocked_id, created_at) VALUES (?, ?, ?)",
                Objects.requireNonNull(blockerId), Objects.requireNonNull(blockedId), Timestamp.from(Instant.now()));
    }

    public void seedPost(UUID postId, UUID ownerId) {
        seedPost(postId, ownerId, "caption", null);
    }

    /** A post with its caption and (bare) cover thumbnail URL, either may be null. */
    public void seedPost(UUID postId, UUID ownerId, String caption, String coverThumbnailUrl) {
        jdbcTemplate.update("""
                INSERT INTO posts (post_id, owner_id, caption, cover_thumbnail_url, deleted, last_event_at)
                VALUES (?, ?, ?, ?, false, ?)
                """, Objects.requireNonNull(postId), Objects.requireNonNull(ownerId), caption, coverThumbnailUrl,
                Timestamp.from(Instant.parse("2026-01-01T00:00:00Z")));
    }

    public void seedComment(UUID commentId, UUID postId, UUID authorId, UUID replyTo) {
        seedComment(commentId, postId, authorId, replyTo, "preview");
    }

    public void seedComment(UUID commentId, UUID postId, UUID authorId, UUID replyTo, String preview) {
        jdbcTemplate.update("""
                INSERT INTO comments (comment_id, post_id, author_id, reply_to, preview, deleted, last_event_at)
                VALUES (?, ?, ?, ?, ?, false, ?)
                """, Objects.requireNonNull(commentId), Objects.requireNonNull(postId),
                Objects.requireNonNull(authorId), replyTo, preview,
                Timestamp.from(Instant.parse("2026-01-01T00:00:00Z")));
    }

    public void seedCollab(UUID collabId, UUID ownerId) {
        seedCollab(collabId, ownerId, "title");
    }

    public void seedCollab(UUID collabId, UUID ownerId, String title) {
        jdbcTemplate.update("""
                INSERT INTO collabs (collab_id, owner_id, title, status, deleted, last_event_at)
                VALUES (?, ?, ?, 'OPEN', false, ?)
                """, Objects.requireNonNull(collabId), Objects.requireNonNull(ownerId), title,
                Timestamp.from(Instant.parse("2026-01-01T00:00:00Z")));
    }

    /** Inserts a notification of {@code type} created now; see the overload. */
    public UUID seedNotification(
            NotificationType type,
            UUID recipientId,
            UUID actorId,
            NotificationTarget target,
            boolean read) {
        return seedNotification(type, recipientId, actorId, target, Instant.now(), read);
    }

    /**
     * Inserts a notification of {@code type} (the target ids the type does not use must be null) into its
     * group, as the create path leaves them: the group is inserted or reused and recomputed from its
     * notifications. {@code read} sets the read state of the whole group (inbox items are read, not rows).
     */
    public UUID seedNotification(
            NotificationType type,
            UUID recipientId,
            UUID actorId,
            NotificationTarget target,
            Instant createdAt,
            boolean read) {
        var notification = Notification.create(type, new SourceEventId(UUID.randomUUID()),
                new RecipientId(recipientId), new ActorId(actorId), Objects.requireNonNull(target),
                Objects.requireNonNull(createdAt));
        jdbcTemplate.update("""
                INSERT INTO notifications (id, recipient_id, actor_id, type, post_id, comment_id, collab_id,
                                           dedup_key, source_event_id, created_at, group_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL)
                """,
                notification.id().value(), recipientId, actorId, type.name(), target.postId(), target.commentId(),
                target.collabId(), notification.dedupKey(), notification.sourceEventId().value(),
                Timestamp.from(notification.createdAt()));
        var groupId = jdbcTemplate.queryForObject("""
                INSERT INTO notification_groups (id, recipient_id, type, category, group_key, post_id, comment_id,
                                                 collab_id, latest_notification_id, latest_actor_id, actor_count,
                                                 last_activity_at, read_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, NULL, now())
                ON CONFLICT (recipient_id, type, group_key) DO UPDATE
                   SET latest_notification_id = notification_groups.latest_notification_id
                RETURNING id
                """, UUID.class,
                UUID.randomUUID(), recipientId, type.name(), type.category().name(), notification.groupKey().value(),
                target.postId(), target.commentId(), target.collabId(), notification.id().value(), actorId,
                Timestamp.from(notification.createdAt()));
        jdbcTemplate.update("UPDATE notifications SET group_id = ? WHERE id = ?", groupId, notification.id().value());
        jdbcTemplate.update("""
                UPDATE notification_groups grp
                   SET latest_notification_id = latest.id,
                       latest_actor_id = latest.actor_id,
                       post_id = latest.post_id,
                       comment_id = latest.comment_id,
                       collab_id = latest.collab_id,
                       actor_count = (SELECT COUNT(DISTINCT member.actor_id) FROM notifications member
                                       WHERE member.group_id = grp.id),
                       last_activity_at = (SELECT MAX(member.created_at) FROM notifications member
                                            WHERE member.group_id = grp.id),
                       read_at = ?
                  FROM (SELECT id, actor_id, post_id, comment_id, collab_id FROM notifications
                         WHERE group_id = ? ORDER BY created_at DESC, id DESC LIMIT 1) latest
                 WHERE grp.id = ?
                """, read ? Timestamp.from(Instant.now()) : null, groupId, groupId);
        return notification.id().value();
    }

    /** Marks the group read, as the mark-read endpoint will. */
    public void markGroupRead(UUID groupId, Instant readAt) {
        jdbcTemplate.update("UPDATE notification_groups SET read_at = ? WHERE id = ?",
                Timestamp.from(Objects.requireNonNull(readAt)), Objects.requireNonNull(groupId));
    }

    /** Inserts a device with this token for the user; returns its id. */
    public UUID seedDevice(UUID userId, String token, DevicePlatform platform, boolean active) {
        var deviceId = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbcTemplate.update("""
                INSERT INTO user_devices (id, user_id, token, platform, active, created_at, last_seen_at,
                                          deactivated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, deviceId, Objects.requireNonNull(userId), Objects.requireNonNull(token),
                Objects.requireNonNull(platform).name(), active, now, now, active ? null : now);
        return deviceId;
    }

    /**
     * Inserts a delivery of the group in any state, as the scheduling or an earlier dispatcher left it
     * (first_pending_at = createdAt); returns its id.
     */
    public UUID seedPushDelivery(
            UUID groupId,
            UUID deviceId,
            PushDeliveryStatus status,
            int attempts,
            Instant lockedAt,
            Instant nextAttemptAt,
            Instant createdAt) {
        var deliveryId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO push_deliveries (id, group_id, device_id, status, attempts, last_error, locked_at,
                                             next_attempt_at, first_pending_at, created_at, sent_at)
                VALUES (?, ?, ?, ?, ?, NULL, ?, ?, ?, ?, NULL)
                """, deliveryId, Objects.requireNonNull(groupId), Objects.requireNonNull(deviceId),
                Objects.requireNonNull(status).name(), attempts, lockedAt == null ? null : Timestamp.from(lockedAt),
                Timestamp.from(Objects.requireNonNull(nextAttemptAt)),
                Timestamp.from(Objects.requireNonNull(createdAt)), Timestamp.from(createdAt));
        return deliveryId;
    }

    /** A PENDING delivery of the group that is due now, as the leading edge writes it. */
    public UUID seedPendingPushDelivery(UUID groupId, UUID deviceId) {
        var now = Instant.now().minusSeconds(1);
        return seedPushDelivery(groupId, deviceId, PushDeliveryStatus.PENDING, 0, null, now, now);
    }

    /** The group (inbox item) id of a notification. */
    public UUID groupIdOf(UUID notificationId) {
        return groupOf(notificationId).id();
    }

    public List<StoredPushDelivery> pushDeliveries() {
        return jdbcTemplate.query("SELECT * FROM push_deliveries ORDER BY created_at, id",
                NotificationIntegrationSeeder::toStoredPushDelivery);
    }

    public StoredPushDelivery pushDelivery(UUID deliveryId) {
        return jdbcTemplate.queryForObject("SELECT * FROM push_deliveries WHERE id = ?",
                NotificationIntegrationSeeder::toStoredPushDelivery, Objects.requireNonNull(deliveryId));
    }

    public List<StoredNotification> notifications() {
        return jdbcTemplate.query("SELECT * FROM notifications ORDER BY created_at, id",
                NotificationIntegrationSeeder::toStoredNotification);
    }

    public List<UUID> notificationIds() {
        return notifications().stream().map(StoredNotification::id).toList();
    }

    /** Every inbox item, newest activity first (the inbox order). */
    public List<StoredNotificationGroup> groups() {
        return jdbcTemplate.query("SELECT * FROM notification_groups ORDER BY last_activity_at DESC, id DESC",
                NotificationIntegrationSeeder::toStoredNotificationGroup);
    }

    /** The group the notification belongs to. */
    public StoredNotificationGroup groupOf(UUID notificationId) {
        return jdbcTemplate.queryForObject("""
                SELECT grp.*
                  FROM notification_groups grp
                  JOIN notifications notification ON notification.group_id = grp.id
                 WHERE notification.id = ?
                """, NotificationIntegrationSeeder::toStoredNotificationGroup, Objects.requireNonNull(notificationId));
    }

    public int processedEvents(UUID eventId) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM processed_events WHERE id = ?", Integer.class,
                Objects.requireNonNull(eventId));
    }

    public int processedEvents() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM processed_events", Integer.class);
    }

    public Map<String, Object> row(String table, String idColumn, UUID id) {
        var rows = jdbcTemplate.queryForList(
                String.format("SELECT * FROM %s WHERE %s = ?", table, idColumn), Objects.requireNonNull(id));
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public int count(String table) {
        return jdbcTemplate.queryForObject(String.format("SELECT COUNT(*) FROM %s", table), Integer.class);
    }

    public static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    private static StoredPushDelivery toStoredPushDelivery(ResultSet resultSet, int rowNumber) throws SQLException {
        return new StoredPushDelivery(
                resultSet.getObject("id", UUID.class),
                resultSet.getObject("group_id", UUID.class),
                resultSet.getObject("device_id", UUID.class),
                PushDeliveryStatus.valueOf(resultSet.getString("status")),
                resultSet.getInt("attempts"),
                resultSet.getString("last_error"),
                toInstant(resultSet.getTimestamp("locked_at")),
                toInstant(resultSet.getTimestamp("next_attempt_at")),
                toInstant(resultSet.getTimestamp("first_pending_at")),
                toInstant(resultSet.getTimestamp("created_at")),
                toInstant(resultSet.getTimestamp("sent_at"))
        );
    }

    private static Instant toInstant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    private static StoredNotification toStoredNotification(ResultSet resultSet, int rowNumber) throws SQLException {
        return new StoredNotification(
                resultSet.getObject("id", UUID.class),
                resultSet.getObject("recipient_id", UUID.class),
                resultSet.getObject("actor_id", UUID.class),
                NotificationType.valueOf(resultSet.getString("type")),
                resultSet.getObject("post_id", UUID.class),
                resultSet.getObject("comment_id", UUID.class),
                resultSet.getObject("collab_id", UUID.class),
                resultSet.getObject("source_event_id", UUID.class),
                resultSet.getTimestamp("created_at").toInstant(),
                resultSet.getObject("group_id", UUID.class)
        );
    }

    private static StoredNotificationGroup toStoredNotificationGroup(ResultSet resultSet, int rowNumber)
            throws SQLException {
        return new StoredNotificationGroup(
                resultSet.getObject("id", UUID.class),
                resultSet.getObject("recipient_id", UUID.class),
                NotificationType.valueOf(resultSet.getString("type")),
                NotificationCategory.valueOf(resultSet.getString("category")),
                resultSet.getString("group_key"),
                resultSet.getObject("post_id", UUID.class),
                resultSet.getObject("comment_id", UUID.class),
                resultSet.getObject("collab_id", UUID.class),
                resultSet.getObject("latest_notification_id", UUID.class),
                resultSet.getObject("latest_actor_id", UUID.class),
                resultSet.getInt("actor_count"),
                toInstant(resultSet.getTimestamp("last_activity_at")),
                toInstant(resultSet.getTimestamp("read_at")),
                toInstant(resultSet.getTimestamp("created_at")),
                toInstant(resultSet.getTimestamp("last_pushed_at"))
        );
    }
}
