package com.app.notificationservice.shared.infrastructure.schema;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaVendorAdapter;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.hibernate.SpringBeanContainer;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import com.app.notificationservice.shared.infrastructure.outbox.OutboxDestinationResolver;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@Testcontainers
class NotificationProductionSchemaValidationIT {

    private static final String SCHEMA = "db/schema/notification-service-prod.sql";

    @Container
    static PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:latest"));

    @BeforeEach
    void resetSchema() {
        execute("DROP SCHEMA IF EXISTS public CASCADE");
        execute("CREATE SCHEMA public");
    }

    @Test
    void shouldCreateTheWholeSchemaOnAnEmptyDatabaseAndStayIdempotent() {
        applySchemaPatch(SCHEMA);
        assertThatNoException().isThrownBy(() -> bootstrapSchema("validate"));

        // Re-running it (every deployment does) must be a no-op
        applySchemaPatch(SCHEMA);
        assertThatNoException().isThrownBy(() -> bootstrapSchema("validate"));
    }

    @Test
    void shouldCreateTheIndexesTheRelayAndTheListenersRelyOn() {
        applySchemaPatch(SCHEMA);

        assertThat(indexDefinition("processed_events", "idx_processed_events_correlation_id"))
                .contains("(correlation_id)");
        assertThat(indexDefinition("outbox_event", "idx_outbox_event_unfinished"))
                .contains("(created_at)", "WHERE", "'PENDING'", "'PROCESSING'");
    }

    @Test
    void shouldCreateTheNotificationKeysAndIndexesTheInboxAndTheCleanupsRelyOn() {
        applySchemaPatch(SCHEMA);

        assertThat(indexDefinition("notifications", "uk_notifications_source_event_recipient"))
                .contains("UNIQUE", "(source_event_id, recipient_id)");
        assertThat(indexDefinition("notifications", "uk_notifications_recipient_dedup_key"))
                .contains("UNIQUE", "(recipient_id, dedup_key)");
        assertThat(indexDefinition("notifications", "idx_notifications_recipient_created_at_id"))
                .contains("(recipient_id, created_at DESC, id DESC)");
        assertThat(indexDefinition("notifications", "idx_notifications_group_id")).contains("(group_id)");
        assertThat(indexDefinition("notifications", "idx_notifications_post_id")).contains("(post_id)");
        assertThat(indexDefinition("notifications", "idx_notifications_comment_id")).contains("(comment_id)");
        assertThat(indexDefinition("notifications", "idx_notifications_collab_id")).contains("(collab_id)");
        assertThat(indexDefinition("notifications", "idx_notifications_actor_id")).contains("(actor_id)");
        assertThat(indexDefinition("comments", "idx_comments_reply_to")).contains("(reply_to)");
        assertThat(indexDefinition("blocks", "pk_blocks")).contains("(blocker_id, blocked_id)");
    }

    @Test
    void shouldCreateTheGroupKeysAndIndexesTheInboxAndTheBadgeRelyOn() {
        applySchemaPatch(SCHEMA);

        assertThat(indexDefinition("notification_groups", "uk_notification_groups_recipient_type_group_key"))
                .contains("UNIQUE", "(recipient_id, type, group_key)");
        assertThat(indexDefinition("notification_groups", "idx_notification_groups_recipient_last_activity_at_id"))
                .contains("(recipient_id, last_activity_at DESC, id DESC)");
        assertThat(indexDefinition("notification_groups",
                "idx_notification_groups_recipient_category_last_activity_at_id"))
                .contains("(recipient_id, category, last_activity_at DESC, id DESC)");
        assertThat(indexDefinition("notification_groups", "idx_notification_groups_recipient_unread"))
                .contains("(recipient_id)", "WHERE (read_at IS NULL)");
        assertThat(columnExists("notifications", "read_at")).isFalse();
        assertThat(indexExists("idx_notifications_recipient_unread")).isFalse();
    }

    @Test
    void shouldBackfillTheGroupsOfATask68DatabaseCarryTheReadStateAndDropTheNotificationReadState() {
        createTask68NotificationsShape();
        var legacy = seedTask68Notifications();

        applySchemaPatch(SCHEMA);

        var jdbc = jdbc();
        assertThat(columnExists("notifications", "read_at")).isFalse();
        assertThat(indexExists("idx_notifications_recipient_unread")).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE group_id IS NULL", Integer.class))
                .isZero();
        assertThat(jdbc.queryForList("""
                SELECT type, group_key, actor_count, latest_actor_id, comment_id, read_at IS NULL AS unread
                  FROM notification_groups
                """)).extracting(row -> tuple(row.get("type"), row.get("group_key"), row.get("actor_count"),
                        row.get("latest_actor_id"), row.get("comment_id"), row.get("unread")))
                .containsExactlyInAnyOrder(
                        tuple("COLLAB_REQUEST", "notification:%s".formatted(legacy.firstRequest()), 1,
                                legacy.actorA(), null, true),
                        tuple("COLLAB_REQUEST", "notification:%s".formatted(legacy.secondRequest()), 1,
                                legacy.actorB(), null, true),
                        tuple("COMMENT_REPLY", "comment:%s".formatted(legacy.repliedComment()), 2, legacy.actorB(),
                                legacy.latestReply(), true),
                        tuple("COMMENT_REPLY", "notification:%s".formatted(legacy.orphanReplyNotification()), 1,
                                legacy.actorC(), legacy.orphanReply(), true),
                        tuple("FOLLOW", "day:2026-12-01", 2, legacy.actorB(), null, false),
                        tuple("FOLLOW", "day:2026-12-02", 1, legacy.actorC(), null, true),
                        tuple("POST_COMMENT", "post:%s".formatted(legacy.post()), 1, legacy.actorA(),
                                legacy.latestComment(), true),
                        tuple("POST_LIKE", "post:%s".formatted(legacy.post()), 3, legacy.actorC(), null, true),
                        tuple("POST_LIKE", "post:%s".formatted(legacy.readPost()), 2, legacy.actorB(), null, false));
        assertThat(jdbc.queryForObject("""
                SELECT read_at FROM notification_groups WHERE group_key = 'day:2026-12-01'
                """, Timestamp.class).toInstant()).isEqualTo(Instant.parse("2026-12-02T08:00:00Z"));
        assertThat(jdbc.queryForObject("""
                SELECT last_activity_at FROM notification_groups WHERE type = 'POST_LIKE' AND actor_count = 3
                """, Timestamp.class).toInstant()).isEqualTo(Instant.parse("2026-12-01T10:02:00Z"));
        assertThatNoException().isThrownBy(() -> bootstrapSchema("validate"));

        var groupsAfterFirstRun = jdbc.queryForList("SELECT * FROM notification_groups ORDER BY id");
        var linksAfterFirstRun = jdbc.queryForList("SELECT id, group_id FROM notifications ORDER BY id");

        applySchemaPatch(SCHEMA);

        assertThat(jdbc.queryForList("SELECT * FROM notification_groups ORDER BY id")).isEqualTo(groupsAfterFirstRun);
        assertThat(jdbc.queryForList("SELECT id, group_id FROM notifications ORDER BY id"))
                .isEqualTo(linksAfterFirstRun);
        assertThatNoException().isThrownBy(() -> bootstrapSchema("validate"));
    }

    @Test
    void shouldCreateTheDeviceAndPushDeliveryKeysAndIndexesTheDispatchersRelyOn() {
        applySchemaPatch(SCHEMA);

        assertThat(indexDefinition("user_devices", "uk_user_devices_token")).contains("UNIQUE", "(token)");
        assertThat(indexDefinition("user_devices", "idx_user_devices_user_id")).contains("(user_id)");
        assertThat(indexDefinition("push_deliveries", "uk_push_deliveries_group_device_pending"))
                .contains("UNIQUE", "(group_id, device_id)", "WHERE", "'PENDING'");
        assertThat(indexDefinition("push_deliveries", "idx_push_deliveries_group_unfinished"))
                .contains("(group_id)", "WHERE", "'PENDING'", "'PROCESSING'");
        assertThat(indexDefinition("push_deliveries", "idx_push_deliveries_unfinished"))
                .contains("(next_attempt_at)", "WHERE", "'PENDING'", "'PROCESSING'");
        assertThat(indexDefinition("push_deliveries", "idx_push_deliveries_created_at")).contains("(created_at)");
        assertThat(columnExists("push_deliveries", "notification_id")).isFalse();
        assertThat(columnExists("push_deliveries", "first_pending_at")).isTrue();
        assertThat(columnExists("notification_groups", "last_pushed_at")).isTrue();
        assertThat(indexExists("uk_push_deliveries_notification_device")).isFalse();
    }

    @Test
    void shouldMigrateTheDeliveriesOfATask73DatabaseToTheirGroupsAndStayIdempotent() {
        createTask73PushShape();
        var legacy = seedTask73Deliveries();

        applySchemaPatch(SCHEMA);

        var jdbc = jdbc();
        assertThat(columnExists("push_deliveries", "notification_id")).isFalse();
        assertThat(indexExists("uk_push_deliveries_notification_device")).isFalse();
        assertThat(indexDefinition("push_deliveries", "uk_push_deliveries_group_device_pending"))
                .contains("UNIQUE", "(group_id, device_id)", "WHERE", "'PENDING'");
        assertThat(jdbc.queryForList("""
                SELECT id, group_id, device_id, status, attempts, first_pending_at, next_attempt_at
                  FROM push_deliveries
                """)).extracting(row -> tuple(row.get("id"), row.get("group_id"), row.get("device_id"),
                        row.get("status"), row.get("attempts"), instant(row.get("first_pending_at")),
                        instant(row.get("next_attempt_at"))))
                .containsExactlyInAnyOrder(
                        tuple(legacy.keptPending(), legacy.likes(), legacy.phone(), "PENDING", 0,
                                Instant.parse("2026-12-01T10:03:00Z"), Instant.parse("2026-12-01T10:05:00Z")),
                        tuple(legacy.processing(), legacy.likes(), legacy.tablet(), "PROCESSING", 1,
                                Instant.parse("2026-12-01T10:06:00Z"), Instant.parse("2026-12-01T10:06:00Z")),
                        tuple(legacy.commentPending(), legacy.comments(), legacy.tablet(), "PENDING", 0,
                                Instant.parse("2026-12-01T11:00:00Z"), Instant.parse("2026-12-01T11:00:00Z")));
        assertThat(jdbc.queryForList("SELECT id, last_pushed_at FROM notification_groups"))
                .extracting(row -> tuple(row.get("id"), instant(row.get("last_pushed_at"))))
                .containsExactlyInAnyOrder(
                        tuple(legacy.likes(), Instant.parse("2026-12-01T10:02:00Z")),
                        tuple(legacy.follows(), null),
                        tuple(legacy.comments(), null));
        assertThatNoException().isThrownBy(() -> bootstrapSchema("validate"));

        var deliveriesAfterFirstRun = jdbc.queryForList("SELECT * FROM push_deliveries ORDER BY id");
        var groupsAfterFirstRun = jdbc.queryForList("SELECT * FROM notification_groups ORDER BY id");

        applySchemaPatch(SCHEMA);

        assertThat(jdbc.queryForList("SELECT * FROM push_deliveries ORDER BY id")).isEqualTo(deliveriesAfterFirstRun);
        assertThat(jdbc.queryForList("SELECT * FROM notification_groups ORDER BY id")).isEqualTo(groupsAfterFirstRun);
        assertThatNoException().isThrownBy(() -> bootstrapSchema("validate"));
    }

    @Test
    void shouldNotDeclareForeignKeysTowardsTheReadModels() {
        applySchemaPatch(SCHEMA);

        assertThat(foreignKeyCount()).isZero();
    }

    @Test
    void shouldRecreateAMissingTableBeforeProductionValidationPasses() {
        applySchemaPatch(SCHEMA);
        execute("DROP TABLE shedlock");

        assertThatThrownBy(() -> bootstrapSchema("validate"))
                .hasRootCauseInstanceOf(Exception.class)
                .hasMessageContaining("shedlock");

        applySchemaPatch(SCHEMA);

        assertThatNoException().isThrownBy(() -> bootstrapSchema("validate"));
    }

    @Test
    void shouldMatchTheTablesHibernateCreatesFromTheEntities() {
        bootstrapSchema("create");

        // The file only adds what is missing: on a schema built from the entities it changes nothing
        applySchemaPatch(SCHEMA);

        assertThatNoException().isThrownBy(() -> bootstrapSchema("validate"));
    }

    /**
     * notifications and notification_groups as task 71 left them (task 72 and 73 changed no table), and
     * push_deliveries as task 69 created it (one row per notification and device).
     */
    private void createTask73PushShape() {
        execute("""
                CREATE TABLE notifications (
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
                CREATE TABLE notification_groups (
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
                    CONSTRAINT pk_notification_groups PRIMARY KEY (id),
                    CONSTRAINT uk_notification_groups_recipient_type_group_key UNIQUE (recipient_id, type, group_key)
                );
                CREATE TABLE push_deliveries (
                    id UUID NOT NULL,
                    notification_id UUID NOT NULL,
                    device_id UUID NOT NULL,
                    status VARCHAR(16) NOT NULL,
                    attempts INTEGER NOT NULL,
                    last_error TEXT,
                    locked_at TIMESTAMP WITH TIME ZONE,
                    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                    sent_at TIMESTAMP WITH TIME ZONE,
                    CONSTRAINT pk_push_deliveries PRIMARY KEY (id),
                    CONSTRAINT uk_push_deliveries_notification_device UNIQUE (notification_id, device_id)
                );
                CREATE INDEX idx_push_deliveries_unfinished
                    ON push_deliveries (next_attempt_at)
                    WHERE status IN ('PENDING', 'PROCESSING');
                """);
    }

    /*
     * Likes (A, B, C on one post): A was sent to both devices (the newest send gives last_pushed_at); B and C
     * each left a PENDING delivery to the phone (coalesced into the one due first, keeping the earlier start),
     * B is being sent to the tablet. A follow whose delivery FAILED, a comment with a SKIPPED and a PENDING
     * delivery, and a PENDING delivery whose notification is gone.
     */
    private LegacyDeliveries seedTask73Deliveries() {
        var legacy = new LegacyDeliveries(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        var jdbc = jdbc();
        var recipient = UUID.randomUUID();
        var postId = UUID.randomUUID();
        legacyGroup(jdbc, legacy.likes(), recipient, "POST_LIKE", "LIKES", "post:" + postId);
        legacyGroup(jdbc, legacy.follows(), recipient, "FOLLOW", "OTHER", "day:2026-12-01");
        legacyGroup(jdbc, legacy.comments(), recipient, "POST_COMMENT", "COMMENTS", "post:" + postId);
        var likeA = legacyMember(jdbc, legacy.likes(), recipient, "POST_LIKE");
        var likeB = legacyMember(jdbc, legacy.likes(), recipient, "POST_LIKE");
        var likeC = legacyMember(jdbc, legacy.likes(), recipient, "POST_LIKE");
        var follow = legacyMember(jdbc, legacy.follows(), recipient, "FOLLOW");
        var comment = legacyMember(jdbc, legacy.comments(), recipient, "POST_COMMENT");

        legacyDelivery(jdbc, UUID.randomUUID(), likeA, legacy.phone(), "SENT", 1, "2026-12-01T10:00:00Z",
                "2026-12-01T10:00:00Z", "2026-12-01T10:01:00Z");
        legacyDelivery(jdbc, UUID.randomUUID(), likeA, legacy.tablet(), "SENT", 1, "2026-12-01T10:00:00Z",
                "2026-12-01T10:00:00Z", "2026-12-01T10:02:00Z");
        legacyDelivery(jdbc, UUID.randomUUID(), likeC, legacy.phone(), "PENDING", 1, "2026-12-01T10:03:00Z",
                "2026-12-01T10:10:00Z", null);
        legacyDelivery(jdbc, legacy.keptPending(), likeB, legacy.phone(), "PENDING", 0, "2026-12-01T10:05:00Z",
                "2026-12-01T10:05:00Z", null);
        legacyDelivery(jdbc, legacy.processing(), likeB, legacy.tablet(), "PROCESSING", 1, "2026-12-01T10:06:00Z",
                "2026-12-01T10:06:00Z", null);
        legacyDelivery(jdbc, UUID.randomUUID(), follow, legacy.phone(), "FAILED", 5, "2026-12-01T09:00:00Z",
                "2026-12-01T09:00:00Z", null);
        legacyDelivery(jdbc, UUID.randomUUID(), comment, legacy.phone(), "SKIPPED", 1, "2026-12-01T11:00:00Z",
                "2026-12-01T11:00:00Z", null);
        legacyDelivery(jdbc, legacy.commentPending(), comment, legacy.tablet(), "PENDING", 0, "2026-12-01T11:00:00Z",
                "2026-12-01T11:00:00Z", null);
        legacyDelivery(jdbc, UUID.randomUUID(), UUID.randomUUID(), legacy.phone(), "PENDING", 0,
                "2026-12-01T12:00:00Z", "2026-12-01T12:00:00Z", null);
        return legacy;
    }

    private static void legacyGroup(JdbcTemplate jdbc, UUID id, UUID recipient, String type, String category,
                                    String groupKey) {
        jdbc.update("""
                INSERT INTO notification_groups (id, recipient_id, type, category, group_key, latest_notification_id,
                                                 latest_actor_id, actor_count, last_activity_at, read_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 1, now(), NULL, now())
                """, id, recipient, type, category, groupKey, UUID.randomUUID(), UUID.randomUUID());
    }

    private static UUID legacyMember(JdbcTemplate jdbc, UUID groupId, UUID recipient, String type) {
        var id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO notifications (id, recipient_id, actor_id, type, dedup_key, source_event_id, created_at,
                                           group_id)
                VALUES (?, ?, ?, ?, ?, ?, now(), ?)
                """, id, recipient, UUID.randomUUID(), type, id.toString(), UUID.randomUUID(), groupId);
        return id;
    }

    private static void legacyDelivery(JdbcTemplate jdbc, UUID id, UUID notificationId, UUID deviceId, String status,
                                       int attempts, String createdAt, String nextAttemptAt, String sentAt) {
        jdbc.update("""
                INSERT INTO push_deliveries (id, notification_id, device_id, status, attempts, last_error, locked_at,
                                             next_attempt_at, created_at, sent_at)
                VALUES (?, ?, ?, ?, ?, NULL, NULL, ?, ?, ?)
                """, id, notificationId, deviceId, status, attempts, Timestamp.from(Instant.parse(nextAttemptAt)),
                Timestamp.from(Instant.parse(createdAt)),
                sentAt == null ? null : Timestamp.from(Instant.parse(sentAt)));
    }

    private static Instant instant(Object timestamp) {
        return timestamp == null ? null : ((Timestamp) timestamp).toInstant();
    }

    private record LegacyDeliveries(
            UUID likes,
            UUID follows,
            UUID comments,
            UUID phone,
            UUID tablet,
            UUID keptPending,
            UUID processing,
            UUID commentPending
    ) {
    }

    /** The notifications table and its unread index as task 68 created them (before group_id). */
    private void createTask68NotificationsShape() {
        execute("""
                CREATE TABLE notifications (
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
                CREATE INDEX idx_notifications_recipient_unread
                    ON notifications (recipient_id)
                    WHERE read_at IS NULL;
                CREATE TABLE comments (
                    comment_id UUID NOT NULL,
                    post_id UUID NOT NULL,
                    author_id UUID NOT NULL,
                    reply_to UUID,
                    preview VARCHAR(100),
                    deleted BOOLEAN NOT NULL,
                    last_event_at TIMESTAMP WITH TIME ZONE NOT NULL,
                    CONSTRAINT pk_comments PRIMARY KEY (comment_id)
                );
                """);
    }

    private LegacyData seedTask68Notifications() {
        var data = new LegacyData(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        var collabId = UUID.randomUUID();
        var firstReply = UUID.randomUUID();
        var firstComment = UUID.randomUUID();
        var read = "2026-12-02T08:00:00Z";
        var jdbc = jdbc();
        jdbc.update("INSERT INTO comments VALUES (?, ?, ?, NULL, 'parent', false, now())",
                data.repliedComment(), data.post(), data.recipient());
        jdbc.update("INSERT INTO comments VALUES (?, ?, ?, ?, 'first', false, now())",
                firstReply, data.post(), data.actorA(), data.repliedComment());
        jdbc.update("INSERT INTO comments VALUES (?, ?, ?, ?, 'second', false, now())",
                data.latestReply(), data.post(), data.actorB(), data.repliedComment());

        legacyNotification(jdbc, UUID.randomUUID(), data, data.actorA(), "POST_LIKE", data.post(), null, null,
                "2026-12-01T10:00:00Z", read);
        legacyNotification(jdbc, UUID.randomUUID(), data, data.actorB(), "POST_LIKE", data.post(), null, null,
                "2026-12-01T10:01:00Z", read);
        legacyNotification(jdbc, UUID.randomUUID(), data, data.actorC(), "POST_LIKE", data.post(), null, null,
                "2026-12-01T10:02:00Z", null);
        legacyNotification(jdbc, UUID.randomUUID(), data, data.actorA(), "POST_LIKE", data.readPost(), null, null,
                "2026-12-01T09:00:00Z", "2026-12-01T12:00:00Z");
        legacyNotification(jdbc, UUID.randomUUID(), data, data.actorB(), "POST_LIKE", data.readPost(), null, null,
                "2026-12-01T09:30:00Z", read);
        legacyNotification(jdbc, UUID.randomUUID(), data, data.actorA(), "POST_COMMENT", data.post(), firstComment,
                null, "2026-12-01T11:00:00Z", null);
        legacyNotification(jdbc, UUID.randomUUID(), data, data.actorA(), "POST_COMMENT", data.post(),
                data.latestComment(), null, "2026-12-01T11:05:00Z", null);
        legacyNotification(jdbc, UUID.randomUUID(), data, data.actorA(), "COMMENT_REPLY", data.post(), firstReply,
                null, "2026-12-01T12:00:00Z", read);
        legacyNotification(jdbc, UUID.randomUUID(), data, data.actorB(), "COMMENT_REPLY", data.post(),
                data.latestReply(), null, "2026-12-01T12:05:00Z", null);
        legacyNotification(jdbc, data.orphanReplyNotification(), data, data.actorC(), "COMMENT_REPLY", data.post(),
                data.orphanReply(), null, "2026-12-01T12:10:00Z", null);
        legacyNotification(jdbc, UUID.randomUUID(), data, data.actorA(), "FOLLOW", null, null, null,
                "2026-12-01T00:30:00Z", "2026-12-01T20:00:00Z");
        legacyNotification(jdbc, UUID.randomUUID(), data, data.actorB(), "FOLLOW", null, null, null,
                "2026-12-01T23:30:00Z", read);
        legacyNotification(jdbc, UUID.randomUUID(), data, data.actorC(), "FOLLOW", null, null, null,
                "2026-12-02T00:30:00Z", null);
        legacyNotification(jdbc, data.firstRequest(), data, data.actorA(), "COLLAB_REQUEST", null, null, collabId,
                "2026-12-01T13:00:00Z", null);
        legacyNotification(jdbc, data.secondRequest(), data, data.actorB(), "COLLAB_REQUEST", null, null, collabId,
                "2026-12-01T13:05:00Z", null);
        return data;
    }

    private static void legacyNotification(
            JdbcTemplate jdbc,
            UUID id,
            LegacyData data,
            UUID actorId,
            String type,
            UUID postId,
            UUID commentId,
            UUID collabId,
            String createdAt,
            String readAt) {
        jdbc.update("""
                INSERT INTO notifications (id, recipient_id, actor_id, type, post_id, comment_id, collab_id, dedup_key,
                                           source_event_id, created_at, read_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, data.recipient(), actorId, type, postId, commentId, collabId, id.toString(),
                UUID.randomUUID(), Timestamp.from(Instant.parse(createdAt)),
                readAt == null ? null : Timestamp.from(Instant.parse(readAt)));
    }

    private record LegacyData(
            UUID recipient,
            UUID actorA,
            UUID actorB,
            UUID actorC,
            UUID post,
            UUID readPost,
            UUID latestComment,
            UUID repliedComment,
            UUID latestReply,
            UUID orphanReply,
            UUID orphanReplyNotification,
            UUID firstRequest,
            UUID secondRequest
    ) {
    }

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
    }

    private boolean columnExists(String tableName, String columnName) {
        return Boolean.TRUE.equals(jdbc().queryForObject("""
                SELECT EXISTS (SELECT 1 FROM information_schema.columns
                                WHERE table_schema = 'public' AND table_name = ? AND column_name = ?)
                """, Boolean.class, tableName, columnName));
    }

    private boolean indexExists(String indexName) {
        return Boolean.TRUE.equals(jdbc().queryForObject(
                "SELECT EXISTS (SELECT 1 FROM pg_indexes WHERE indexname = ?)", Boolean.class, indexName));
    }

    private String indexDefinition(String tableName, String indexName) {
        try (Connection connection = connect();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT indexdef FROM pg_indexes WHERE tablename = '%s' AND indexname = '%s'"
                             .formatted(tableName, indexName))) {
            assertThat(resultSet.next()).as("index %s on %s", indexName, tableName).isTrue();
            return resultSet.getString("indexdef");
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException("Failed to inspect index " + indexName, exception);
        }
    }

    private int foreignKeyCount() {
        try (Connection connection = connect();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT COUNT(*) FROM information_schema.table_constraints "
                             + "WHERE constraint_type = 'FOREIGN KEY'")) {
            resultSet.next();
            return resultSet.getInt(1);
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException("Failed to count foreign keys", exception);
        }
    }

    /*
     * Runs the whole script in one simple-query call, as psql would. Splitting it on ';'
     * (ResourceDatabasePopulator) breaks the DO $$ ... $$ blocks migrations may use.
     */
    private void applySchemaPatch(String resourcePath) {
        try {
            execute(new ClassPathResource(resourcePath).getContentAsString(StandardCharsets.UTF_8));
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Failed to read " + resourcePath, exception);
        }
    }

    private void execute(String sql) {
        try (Connection connection = connect();
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to execute SQL: " + sql, exception);
        }
    }

    private static Connection connect() throws java.sql.SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private void bootstrapSchema(String ddlAuto) {
        LocalContainerEntityManagerFactoryBean entityManagerFactory = new LocalContainerEntityManagerFactoryBean();
        entityManagerFactory.setDataSource(dataSource());
        entityManagerFactory.setPackagesToScan("com.app.notificationservice");
        entityManagerFactory.setJpaVendorAdapter(jpaVendorAdapter());
        entityManagerFactory.setJpaPropertyMap(Map.of(
                "hibernate.hbm2ddl.auto", ddlAuto,
                "hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect",
                "hibernate.resource.beans.container", entityListenerBeans(),
                // Same naming as Spring Boot in production (snake_case columns), so the
                // validated mapping is the one prod validates
                "hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy",
                "hibernate.implicit_naming_strategy", "org.springframework.boot.hibernate.SpringImplicitNamingStrategy"
        ));

        try {
            entityManagerFactory.afterPropertiesSet();
            var emf = entityManagerFactory.getObject();
            if (emf != null) {
                emf.close();
            }
        } finally {
            entityManagerFactory.destroy();
        }
    }

    /*
     * Without Spring, Hibernate cannot build entity listeners that take constructor
     * arguments (OutboxDestinationResolver needs the publishers). Schema bootstrap and
     * validation never fire them, so an instance with no publishers is enough.
     */
    private static SpringBeanContainer entityListenerBeans() {
        var beanFactory = new DefaultListableBeanFactory();
        beanFactory.registerSingleton("outboxDestinationResolver", new OutboxDestinationResolver(List.of()));
        return new SpringBeanContainer(beanFactory);
    }

    private DataSource dataSource() {
        HikariConfig config = new HikariConfig();
        config.setDriverClassName(org.postgresql.Driver.class.getName());
        config.setJdbcUrl(POSTGRES.getJdbcUrl());
        config.setUsername(POSTGRES.getUsername());
        config.setPassword(POSTGRES.getPassword());
        config.setMaximumPoolSize(1);
        config.setMinimumIdle(1);
        config.setAutoCommit(false);
        return new HikariDataSource(config);
    }

    private JpaVendorAdapter jpaVendorAdapter() {
        HibernateJpaVendorAdapter adapter = new HibernateJpaVendorAdapter();
        adapter.setShowSql(false);
        adapter.setGenerateDdl(false);
        adapter.setDatabasePlatform("org.hibernate.dialect.PostgreSQLDialect");
        return adapter;
    }
}
