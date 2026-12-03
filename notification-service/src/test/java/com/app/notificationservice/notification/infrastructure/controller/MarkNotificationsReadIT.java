package com.app.notificationservice.notification.infrastructure.controller;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationIds;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.infrastructure.dto.NotificationPageResponse;
import com.app.notificationservice.notification.infrastructure.dto.UnreadCountResponse;
import com.app.notificationservice.shared.infrastructure.mapper.JsonMapper;
import com.app.notificationservice.shared.infrastructure.security.ApiErrorCode;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;
import com.app.notificationservice.shared.testutil.StoredNotificationGroup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class MarkNotificationsReadIT {

    private static final String PATH = "/api/notifications/read";
    private static final String UNREAD_COUNT_PATH = "/api/notifications/unread-count";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    // In the past whatever the machine clock, so the default upTo (now) covers it
    private static final Instant BASE = Instant.now().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MICROS);

    private final UUID me = UUID.randomUUID();
    private final UUID someoneElse = UUID.randomUUID();

    @Autowired
    private WebApplicationContext webApplicationContext;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private JsonMapper jsonMapper;
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private MockMvc mockMvc;
    private NotificationIntegrationSeeder seeder;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
        seeder = new NotificationIntegrationSeeder(jdbcTemplate);
        seeder.reset();
    }

    @Test
    void shouldMarkOnlyTheGivenItemsReadAndAnswerTheNewUnreadCount() throws Exception {
        var x = seedPostLike(me, UUID.randomUUID(), BASE);
        var y = seedFollow(me, BASE.minusSeconds(1));
        var z = seedPostLike(me, UUID.randomUUID(), BASE.minusSeconds(2));

        var unreadCount = markRead(me, Map.of("ids", List.of(x.toString(), y.toString())));

        assertThat(unreadCount).isEqualTo(1);
        assertThat(group(x).readAt()).isNotNull();
        assertThat(group(y).readAt()).isNotNull();
        assertThat(group(z).unread()).isTrue();
        assertThat(unreadCountEndpoint(me)).isEqualTo(unreadCount);
    }

    @Test
    void shouldChangeNothingWhenTheSameCallIsRepeated() throws Exception {
        var x = seedPostLike(me, UUID.randomUUID(), BASE);
        var y = seedPostLike(me, UUID.randomUUID(), BASE.minusSeconds(1));
        seedPostLike(me, UUID.randomUUID(), BASE.minusSeconds(2));
        var body = Map.of("ids", List.of(x.toString(), y.toString()));
        var first = markRead(me, body);
        var groupsAfterFirstCall = seeder.groups();

        var second = markRead(me, body);

        assertThat(second).isEqualTo(first).isEqualTo(1);
        assertThat(seeder.groups()).isEqualTo(groupsAfterFirstCall);
    }

    @Test
    void shouldIgnoreAnotherUsersItemsAndUnknownIdsSilently() throws Exception {
        var mine = seedPostLike(me, UUID.randomUUID(), BASE);
        var othersItem = seedPostLike(someoneElse, UUID.randomUUID(), BASE);
        var othersSecondItem = seedFollow(someoneElse, BASE.minusSeconds(1));
        var othersGroupBefore = group(othersItem);

        var onlyForeignIds = markRead(me, Map.of("ids", List.of(othersItem.toString(), UUID.randomUUID().toString())));
        var mixed = markRead(me, Map.of("ids", List.of(othersSecondItem.toString(), mine.toString())));

        assertThat(onlyForeignIds).isEqualTo(1);
        assertThat(mixed).isZero();
        assertThat(group(mine).readAt()).isNotNull();
        assertThat(group(othersItem)).isEqualTo(othersGroupBefore);
        assertThat(group(othersSecondItem).unread()).isTrue();
        assertThat(unreadCountEndpoint(someoneElse)).isEqualTo(2);
    }

    @Test
    void shouldLeaveUnreadAnItemThatGotActivityAfterUpTo() throws Exception {
        var seen = seedPostLike(me, UUID.randomUUID(), BASE.minusSeconds(10));
        var newer = seedPostLike(me, UUID.randomUUID(), BASE.plusSeconds(10));
        var atUpTo = seedFollow(me, BASE);

        var unreadCount = markRead(me, Map.of(
                "ids", List.of(seen.toString(), newer.toString(), atUpTo.toString()),
                "upTo", BASE.toString()));

        assertThat(unreadCount).isEqualTo(1);
        assertThat(group(seen).readAt()).isNotNull();
        assertThat(group(atUpTo).readAt()).as("activity exactly at upTo was seen").isNotNull();
        assertThat(group(newer).unread()).isTrue();
    }

    @Test
    void shouldLeaveUnreadAnItemThatMovedToTheTopAfterTheClientLoadedIt() throws Exception {
        var postId = UUID.randomUUID();
        seedPostLike(me, postId, BASE);
        seedPostLike(me, UUID.randomUUID(), BASE.minusSeconds(1));
        var loaded = list(me);
        var newestShown = loaded.items().getFirst().createdAt();
        var ids = loaded.items().stream().map(item -> item.id().toString()).toList();

        seedPostLike(me, postId, BASE.plusSeconds(30));
        var unreadCount = markRead(me, Map.of("ids", ids, "upTo", newestShown.toString()));

        var items = list(me).items();
        assertThat(unreadCount).isEqualTo(1);
        assertThat(items.getFirst().post().postId()).isEqualTo(postId);
        assertThat(items.getFirst().read()).isFalse();
        assertThat(items.getFirst().actorCount()).isEqualTo(2);
        assertThat(items.get(1).read()).isTrue();
    }

    @Test
    void shouldLeaveUnreadAnItemWhoseNewActivityCommitsWhileTheUpdateWaitsForItsLock() throws Exception {
        var x = seedPostLike(me, UUID.randomUUID(), BASE);
        var y = seedPostLike(me, UUID.randomUUID(), BASE.minusSeconds(1));
        var body = Map.of("ids", List.of(x.toString(), y.toString()), "upTo", BASE.toString());

        CompletableFuture<Long> pending;
        try (var newActivity = dataSource.getConnection()) {
            newActivity.setAutoCommit(false);
            try (var statement = newActivity.prepareStatement(
                    "UPDATE notification_groups SET last_activity_at = ?, read_at = NULL WHERE id = ?")) {
                statement.setTimestamp(1, Timestamp.from(BASE.plusSeconds(5)));
                statement.setObject(2, group(x).id());
                statement.executeUpdate();
            }

            pending = CompletableFuture.supplyAsync(() -> markReadUnchecked(me, body));
            await().atMost(TIMEOUT).until(this::sessionsWaitingForALock, waiting -> waiting > 0);
            newActivity.commit();
        }

        assertThat(pending.get()).isEqualTo(1);
        assertThat(group(x).unread()).isTrue();
        assertThat(group(x).lastActivityAt()).isEqualTo(BASE.plusSeconds(5));
        assertThat(group(y).readAt()).isNotNull();
    }

    @Test
    void shouldCollapseDuplicateIdsWhateverTheirCase() throws Exception {
        var x = seedPostLike(me, UUID.randomUUID(), BASE);
        seedPostLike(me, UUID.randomUUID(), BASE.minusSeconds(1));

        var unreadCount = markRead(me, Map.of("ids",
                List.of(x.toString(), x.toString().toUpperCase(Locale.ROOT), x.toString())));

        assertThat(unreadCount).isEqualTo(1);
        assertThat(group(x).readAt()).isNotNull();
    }

    @Test
    void shouldMarkAHundredItemsWithOneUpdateAndOneCount() throws Exception {
        var ids = new ArrayList<String>();
        for (var index = 0; index < NotificationIds.MAX_SIZE; index++) {
            ids.add(seedPostLike(me, UUID.randomUUID(), BASE.minusSeconds(index)).toString());
        }
        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistics.clear();
        var unreadCount = markRead(me, Map.of("ids", ids));
        var statements = statistics.getPrepareStatementCount();

        assertThat(unreadCount).isZero();
        assertThat(seeder.groups()).allSatisfy(stored -> assertThat(stored.readAt()).isNotNull());
        assertThat(statements).as("one UPDATE for every id + the unread count").isEqualTo(2);
    }

    @ParameterizedTest
    @MethodSource("invalidIds")
    void shouldAnswerInvalidNotificationIdsAndMarkNothing(String body) throws Exception {
        var x = seedPostLike(me, UUID.randomUUID(), BASE);

        mockMvc.perform(post(PATH).with(user(me)).contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("<valid>", group(x).id().toString())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("invalid_notification_ids"));

        assertThat(group(x).unread()).isTrue();
    }

    static Stream<Arguments> invalidIds() {
        var hundredAndOne = new StringBuilder("\"<valid>\"");
        for (var index = 0; index < NotificationIds.MAX_SIZE; index++) {
            hundredAndOne.append(",\"").append(UUID.randomUUID()).append('"');
        }
        return Stream.of(
                Arguments.of("{\"ids\":[]}"),
                Arguments.of("{}"),
                Arguments.of("{\"ids\":null}"),
                Arguments.of("{\"ids\":[" + hundredAndOne + "]}"),
                Arguments.of("{\"ids\":[\"<valid>\",\"not-a-uuid\"]}"),
                Arguments.of("{\"ids\":[\"<valid>\",\"1-1-1-1-1\"]}"),
                Arguments.of("{\"ids\":[\"<valid>\",null]}"),
                Arguments.of("{\"ids\":[\"<valid>\",\"\"]}")
        );
    }

    @ParameterizedTest
    @MethodSource("malformedBodies")
    void shouldAnswerValidationErrorForAMalformedBodyOrUpTo(String body) throws Exception {
        var x = seedPostLike(me, UUID.randomUUID(), BASE);

        mockMvc.perform(post(PATH).with(user(me)).contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("<valid>", group(x).id().toString())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ApiErrorCode.VALIDATION_ERROR.name()));

        assertThat(group(x).unread()).isTrue();
    }

    static Stream<Arguments> malformedBodies() {
        return Stream.of(
                Arguments.of("{\"ids\":[\"<valid>\"],\"upTo\":\"yesterday\"}"),
                Arguments.of("{\"ids\":[\"<valid>\"],\"upTo\":\"2026-13-01T00:00:00Z\"}"),
                Arguments.of("{\"ids\":\"<valid>\"}"),
                Arguments.of("{\"ids\":[\"<valid>\"]"),
                Arguments.of("")
        );
    }

    @Test
    void shouldAnswer401WithoutJwt() throws Exception {
        var x = seedPostLike(me, UUID.randomUUID(), BASE);

        mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.toJson(Map.of("ids", List.of(group(x).id().toString())))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value(ApiErrorCode.INVALID_JWT.name()));

        assertThat(group(x).unread()).isTrue();
    }

    /** Seeds an unread POST_LIKE item and returns its id (the group id, what the app sends). */
    private UUID seedPostLike(UUID recipientId, UUID postId, Instant createdAt) {
        var notificationId = seeder.seedNotification(NotificationType.POST_LIKE, recipientId, UUID.randomUUID(),
                NotificationTarget.post(postId), createdAt, false);
        return seeder.groupOf(notificationId).id();
    }

    private UUID seedFollow(UUID recipientId, Instant createdAt) {
        var notificationId = seeder.seedNotification(NotificationType.FOLLOW, recipientId, UUID.randomUUID(),
                NotificationTarget.none(), createdAt, false);
        return seeder.groupOf(notificationId).id();
    }

    private StoredNotificationGroup group(UUID groupId) {
        return seeder.groups().stream().filter(stored -> stored.id().equals(groupId)).findFirst().orElseThrow();
    }

    private long markRead(UUID userId, Map<String, ?> body) throws Exception {
        var response = mockMvc.perform(post(PATH).with(user(userId)).contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.toJson(body)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return jsonMapper.fromJson(response, UnreadCountResponse.class).unreadCount();
    }

    private long markReadUnchecked(UUID userId, Map<String, ?> body) {
        try {
            return markRead(userId, body);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private long unreadCountEndpoint(UUID userId) throws Exception {
        var response = mockMvc.perform(get(UNREAD_COUNT_PATH).with(user(userId)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return jsonMapper.fromJson(response, UnreadCountResponse.class).unreadCount();
    }

    private NotificationPageResponse list(UUID userId) throws Exception {
        var response = mockMvc.perform(get("/api/notifications").with(user(userId)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return jsonMapper.fromJson(response, NotificationPageResponse.class);
    }

    private int sessionsWaitingForALock() {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM pg_stat_activity
                 WHERE datname = current_database() AND wait_event_type = 'Lock'
                """, Integer.class);
    }

    private static RequestPostProcessor user(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()));
    }
}
