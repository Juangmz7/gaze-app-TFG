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

import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.Notification;
import com.app.notificationservice.notification.domain.model.valueobj.ActorId;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.notification.domain.model.valueobj.SourceEventId;

/** Database setup and read-back shared by the integration tests (read models, notifications). */
public final class NotificationIntegrationSeeder {

    private final JdbcTemplate jdbcTemplate;

    public NotificationIntegrationSeeder(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
    }

    public void reset() {
        jdbcTemplate.execute("TRUNCATE TABLE notifications, users, blocks, posts, comments, collabs, processed_events");
    }

    public void seedUser(UUID userId, String username, String accountStatus) {
        jdbcTemplate.update("""
                INSERT INTO users (user_id, username, picture_url, account_status, last_event_at)
                VALUES (?, ?, NULL, ?, ?)
                """, Objects.requireNonNull(userId), username, Objects.requireNonNull(accountStatus),
                Timestamp.from(Instant.parse("2026-01-01T00:00:00Z")));
    }

    public void seedBlock(UUID blockerId, UUID blockedId) {
        jdbcTemplate.update("INSERT INTO blocks (blocker_id, blocked_id, created_at) VALUES (?, ?, ?)",
                Objects.requireNonNull(blockerId), Objects.requireNonNull(blockedId), Timestamp.from(Instant.now()));
    }

    public void seedPost(UUID postId, UUID ownerId) {
        jdbcTemplate.update("""
                INSERT INTO posts (post_id, owner_id, caption, cover_thumbnail_url, deleted, last_event_at)
                VALUES (?, ?, 'caption', NULL, false, ?)
                """, Objects.requireNonNull(postId), Objects.requireNonNull(ownerId),
                Timestamp.from(Instant.parse("2026-01-01T00:00:00Z")));
    }

    public void seedComment(UUID commentId, UUID postId, UUID authorId, UUID replyTo) {
        jdbcTemplate.update("""
                INSERT INTO comments (comment_id, post_id, author_id, reply_to, preview, deleted, last_event_at)
                VALUES (?, ?, ?, ?, 'preview', false, ?)
                """, Objects.requireNonNull(commentId), Objects.requireNonNull(postId),
                Objects.requireNonNull(authorId), replyTo, Timestamp.from(Instant.parse("2026-01-01T00:00:00Z")));
    }

    public void seedCollab(UUID collabId, UUID ownerId) {
        jdbcTemplate.update("""
                INSERT INTO collabs (collab_id, owner_id, title, status, deleted, last_event_at)
                VALUES (?, ?, 'title', 'OPEN', false, ?)
                """, Objects.requireNonNull(collabId), Objects.requireNonNull(ownerId),
                Timestamp.from(Instant.parse("2026-01-01T00:00:00Z")));
    }

    /** Inserts a notification of {@code type}; the target ids the type does not use must be null. */
    public UUID seedNotification(
            NotificationType type,
            UUID recipientId,
            UUID actorId,
            NotificationTarget target,
            boolean read) {
        var notification = Notification.create(type, new SourceEventId(UUID.randomUUID()),
                new RecipientId(recipientId), new ActorId(actorId), Objects.requireNonNull(target), Instant.now());
        jdbcTemplate.update("""
                INSERT INTO notifications (id, recipient_id, actor_id, type, post_id, comment_id, collab_id,
                                           dedup_key, source_event_id, created_at, read_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                notification.id().value(), recipientId, actorId, type.name(), target.postId(), target.commentId(),
                target.collabId(), notification.dedupKey(), notification.sourceEventId().value(),
                Timestamp.from(notification.createdAt()), read ? Timestamp.from(Instant.now()) : null);
        return notification.id().value();
    }

    public List<StoredNotification> notifications() {
        return jdbcTemplate.query("SELECT * FROM notifications ORDER BY created_at, id",
                NotificationIntegrationSeeder::toStoredNotification);
    }

    public List<UUID> notificationIds() {
        return notifications().stream().map(StoredNotification::id).toList();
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

    private static StoredNotification toStoredNotification(ResultSet resultSet, int rowNumber) throws SQLException {
        var readAt = resultSet.getTimestamp("read_at");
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
                readAt == null ? null : readAt.toInstant()
        );
    }
}
