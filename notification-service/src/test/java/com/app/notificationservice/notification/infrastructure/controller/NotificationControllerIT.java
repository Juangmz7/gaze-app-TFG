package com.app.notificationservice.notification.infrastructure.controller;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.infrastructure.dto.NotificationItemResponse;
import com.app.notificationservice.notification.infrastructure.dto.NotificationPageResponse;
import com.app.notificationservice.notification.infrastructure.dto.UnreadCountResponse;
import com.app.notificationservice.shared.infrastructure.mapper.JsonMapper;
import com.app.notificationservice.shared.infrastructure.security.ApiErrorCode;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;
import com.app.notificationservice.shared.testutil.StoredNotificationGroup;

import static com.app.notificationservice.shared.testutil.AzureStorageTestConstants.AZURITE_ACCOUNT_URL;
import static com.app.notificationservice.shared.testutil.AzureStorageTestConstants.CONTAINER;
import static com.app.notificationservice.shared.testutil.AzureStorageTestConstants.READ_PERMISSION;
import static com.app.notificationservice.shared.testutil.AzureStorageTestConstants.queryParameters;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class NotificationControllerIT {

    private static final String PATH = "/api/notifications";
    private static final String UNREAD_COUNT_PATH = PATH + "/unread-count";
    private static final String ACCEPTED = "ACCEPTED";
    private static final Instant BASE = Instant.parse("2026-12-01T12:00:00Z");
    private static final String BLOB_BASE_URL = AZURITE_ACCOUNT_URL + "/" + CONTAINER;

    private final UUID me = UUID.randomUUID();
    private final UUID someoneElse = UUID.randomUUID();

    @Autowired
    private WebApplicationContext webApplicationContext;
    @Autowired
    private JdbcTemplate jdbcTemplate;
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
    void shouldPageFortyFiveItemsInPagesOfTwentyTwentyAndFiveNewestFirstAcrossTies() throws Exception {
        for (var index = 0; index < 45; index++) {
            // three items share each timestamp, so the id breaks the ties
            seedPostLike(me, UUID.randomUUID(), BASE.minusSeconds(index / 3), false);
        }
        var expected = seeder.groups().stream().map(StoredNotificationGroup::id).toList();

        var first = list(me, "?limit=20");
        var second = list(me, "?limit=20&cursor=" + first.nextCursor());
        var third = list(me, "?limit=20&cursor=" + second.nextCursor());

        assertThat(first.items()).hasSize(20);
        assertThat(second.items()).hasSize(20);
        assertThat(third.items()).hasSize(5);
        assertThat(first.nextCursor()).isNotNull();
        assertThat(second.nextCursor()).isNotNull();
        assertThat(third.nextCursor()).isNull();
        var listed = Stream.of(first, second, third).flatMap(page -> page.items().stream())
                .map(NotificationItemResponse::id).toList();
        assertThat(new HashSet<>(listed)).hasSize(45);
        assertThat(listed).containsExactlyElementsOf(expected);
    }

    @Test
    void shouldReturnTwentyItemsByDefaultAndNeverAnotherUsersItems() throws Exception {
        for (var index = 0; index < 21; index++) {
            seedPostLike(me, UUID.randomUUID(), BASE.minusSeconds(index), false);
        }
        seedPostLike(someoneElse, UUID.randomUUID(), BASE.plusSeconds(60), false);

        var page = list(me, "");

        assertThat(page.items()).hasSize(20);
        assertThat(page.nextCursor()).isNotNull();
        assertThat(page.unreadCount()).isEqualTo(21);
        assertThat(list(me, "?cursor=" + page.nextCursor()).items()).hasSize(1);
        assertThat(list(someoneElse, "").items()).hasSize(1);
    }

    @Test
    void shouldListReadAndUnreadItemsTogetherAndCountOnlyTheUnreadOnes() throws Exception {
        var readLike = seedPostLike(me, UUID.randomUUID(), BASE, true);
        var unreadLike = seedPostLike(me, UUID.randomUUID(), BASE.minusSeconds(1), false);
        var unreadFollow = seedFollow(me, BASE.minusSeconds(2), false);
        seedPostLike(someoneElse, UUID.randomUUID(), BASE, false);

        var page = list(me, "");

        assertThat(page.items()).extracting(NotificationItemResponse::id)
                .containsExactly(groupId(readLike), groupId(unreadLike), groupId(unreadFollow));
        assertThat(page.items()).extracting(NotificationItemResponse::read).containsExactly(true, false, false);
        assertThat(page.items().getFirst().readAt()).isNotNull();
        assertThat(page.items().get(1).readAt()).isNull();
        assertThat(page.unreadCount()).isEqualTo(2);
        assertThat(unreadCount(me)).isEqualTo(2);
        assertThat(unreadCount(someoneElse)).isEqualTo(1);
    }

    @Test
    void shouldFilterByTheCategoryOfTheAppAndListOtherItemsOnlyWithAll() throws Exception {
        var types = seedOneOfEachType();

        assertThat(typesListed("likes")).containsExactlyInAnyOrder(NotificationType.POST_LIKE,
                NotificationType.COMMENT_LIKE);
        assertThat(typesListed("comments")).containsExactlyInAnyOrder(NotificationType.POST_COMMENT,
                NotificationType.COMMENT_REPLY);
        assertThat(typesListed("collaborations")).containsExactlyInAnyOrder(NotificationType.COLLAB_REQUEST,
                NotificationType.COLLAB_REQUEST_ACCEPTED, NotificationType.COLLAB_REQUEST_DECLINED);
        assertThat(typesListed("all")).containsExactlyInAnyOrderElementsOf(types);
        assertThat(list(me, "").items()).extracting(NotificationItemResponse::type)
                .containsExactlyInAnyOrderElementsOf(types)
                .contains(NotificationType.FOLLOW, NotificationType.POST_SHARE);
    }

    @Test
    void shouldPageAFilteredListWithItsOwnCursor() throws Exception {
        seedOneOfEachType();

        var first = list(me, "?filter=collaborations&limit=2");
        var second = list(me, "?filter=collaborations&limit=2&cursor=" + first.nextCursor());

        assertThat(first.items()).hasSize(2);
        assertThat(second.items()).hasSize(1);
        assertThat(second.nextCursor()).isNull();
        assertThat(Stream.concat(first.items().stream(), second.items().stream()).map(NotificationItemResponse::type))
                .containsExactlyInAnyOrder(NotificationType.COLLAB_REQUEST, NotificationType.COLLAB_REQUEST_ACCEPTED,
                        NotificationType.COLLAB_REQUEST_DECLINED);
        assertThat(first.unreadCount()).isEqualTo(9);
    }

    @Test
    void shouldShowAPostCommentItemWithItsPostTheLatestCommentAndTheLatestCommenter() throws Exception {
        var postId = UUID.randomUUID();
        var alice = UUID.randomUUID();
        var bob = UUID.randomUUID();
        seeder.seedUser(alice, "alice", ACCEPTED);
        seeder.seedUser(bob, "bob", ACCEPTED);
        seeder.seedPost(postId, me, "Sunset over the bay", null);
        var firstComment = UUID.randomUUID();
        var latestComment = UUID.randomUUID();
        seeder.seedComment(firstComment, postId, alice, null, "first!");
        seeder.seedComment(latestComment, postId, bob, null, "great shot");
        seeder.seedNotification(NotificationType.POST_COMMENT, me, alice,
                NotificationTarget.comment(postId, firstComment), BASE.minusSeconds(10), false);
        var latest = seeder.seedNotification(NotificationType.POST_COMMENT, me, bob,
                NotificationTarget.comment(postId, latestComment), BASE, false);

        var item = list(me, "").items().getFirst();

        assertThat(item.id()).isEqualTo(groupId(latest));
        assertThat(item.type()).isEqualTo(NotificationType.POST_COMMENT);
        assertThat(item.category()).isEqualTo("comments");
        assertThat(item.createdAt()).isEqualTo(BASE);
        assertThat(item.actor().userId()).isEqualTo(bob);
        assertThat(item.actor().username()).isEqualTo("bob");
        assertThat(item.actorCount()).isEqualTo(2);
        assertThat(item.post().postId()).isEqualTo(postId);
        assertThat(item.post().caption()).isEqualTo("Sunset over the bay");
        assertThat(item.post().coverThumbnailUrl()).isNull();
        assertThat(item.commentId()).isEqualTo(latestComment);
        assertThat(item.preview()).isEqualTo("great shot");
        assertThat(item.collabId()).isNull();
        assertThat(item.collabTitle()).isNull();
    }

    @Test
    void shouldSpellTheFieldsOfTheItemContract() throws Exception {
        var collabId = UUID.randomUUID();
        var requester = UUID.randomUUID();
        seeder.seedUser(requester, "carol", ACCEPTED);
        seeder.seedCollab(collabId, me, "Night shoot");
        seeder.seedNotification(NotificationType.COLLAB_REQUEST, me, requester, NotificationTarget.collab(collabId),
                BASE, false);

        mockMvc.perform(get(PATH).with(user(me)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").isString())
                .andExpect(jsonPath("$.items[0].type").value(NotificationType.COLLAB_REQUEST.name()))
                .andExpect(jsonPath("$.items[0].category").value("collaborations"))
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-12-01T12:00:00Z"))
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[0].readAt").value(nullValue()))
                .andExpect(jsonPath("$.items[0].actor.userId").value(requester.toString()))
                .andExpect(jsonPath("$.items[0].actor.username").value("carol"))
                .andExpect(jsonPath("$.items[0].actor.pictureUrl").value(nullValue()))
                .andExpect(jsonPath("$.items[0].actorCount").value(1))
                .andExpect(jsonPath("$.items[0].post").value(nullValue()))
                .andExpect(jsonPath("$.items[0].commentId").value(nullValue()))
                .andExpect(jsonPath("$.items[0].preview").value(nullValue()))
                .andExpect(jsonPath("$.items[0].collabId").value(collabId.toString()))
                .andExpect(jsonPath("$.items[0].collabTitle").value("Night shoot"))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()))
                .andExpect(jsonPath("$.unreadCount").value(1));
    }

    @Test
    void shouldFallBackToNullsForAnActorThatIsNotProjectedOrDeleted() throws Exception {
        var ghost = UUID.randomUUID();
        var deleted = UUID.randomUUID();
        seeder.seedUser(deleted, "gone", "DELETED", BLOB_BASE_URL + "/avatars/gone.jpg");
        var ghostFollow = seeder.seedNotification(NotificationType.FOLLOW, me, ghost, NotificationTarget.none(),
                BASE, false);
        var deletedLike = seedPostLike(me, UUID.randomUUID(), deleted, BASE.minusSeconds(1));

        var items = list(me, "").items();

        assertThat(items).extracting(NotificationItemResponse::id)
                .containsExactly(groupId(ghostFollow), groupId(deletedLike));
        assertThat(items.getFirst().actor().userId()).isEqualTo(ghost);
        assertThat(items.getFirst().actor().username()).isNull();
        assertThat(items.getFirst().actor().pictureUrl()).isNull();
        assertThat(items.get(1).actor().userId()).isEqualTo(deleted);
        assertThat(items.get(1).actor().username()).isNull();
        assertThat(items.get(1).actor().pictureUrl()).isNull();
    }

    @Test
    void shouldReturnSignedUrlsInResponsesAndKeepThemBareInTheDatabase() throws Exception {
        var actor = UUID.randomUUID();
        var postId = UUID.randomUUID();
        var pictureUrl = BLOB_BASE_URL + "/avatars/" + actor + "/picture.jpg";
        var coverUrl = BLOB_BASE_URL + "/posts/" + postId + "/thumbnail.jpg";
        seeder.seedUser(actor, "dave", ACCEPTED, pictureUrl);
        seeder.seedPost(postId, me, "caption", coverUrl);
        var like = seeder.seedNotification(NotificationType.POST_LIKE, me, actor, NotificationTarget.post(postId),
                BASE, false);

        var listed = list(me, "").items().getFirst();
        var single = item(me, groupId(like));

        for (var item : List.of(listed, single)) {
            assertThat(item.actor().pictureUrl()).startsWith(pictureUrl + "?");
            assertThat(item.post().coverThumbnailUrl()).startsWith(coverUrl + "?");
            assertThat(queryParameters(item.actor().pictureUrl()))
                    .containsEntry("sp", READ_PERMISSION).containsKey("sig").containsKey("se");
            assertThat(queryParameters(item.post().coverThumbnailUrl()))
                    .containsEntry("sp", READ_PERMISSION).containsKey("sig");
        }
        assertThat(seeder.row("users", "user_id", actor)).containsEntry("picture_url", pictureUrl);
        assertThat(seeder.row("posts", "post_id", postId)).containsEntry("cover_thumbnail_url", coverUrl);
    }

    @Test
    void shouldReturnUrlsOutsideTheMediaContainerUnchanged() throws Exception {
        var actor = UUID.randomUUID();
        var foreignUrl = "https://cdn.example.com/avatars/legacy.png";
        seeder.seedUser(actor, "erin", ACCEPTED, foreignUrl);
        seeder.seedNotification(NotificationType.FOLLOW, me, actor, NotificationTarget.none(), BASE, false);

        assertThat(list(me, "").items().getFirst().actor().pictureUrl()).isEqualTo(foreignUrl);
    }

    @Test
    void shouldReadOnePageWithOneItemQueryAndOneCountWhateverTheNumberOfItems() throws Exception {
        for (var index = 0; index < 20; index++) {
            var actor = UUID.randomUUID();
            var postId = UUID.randomUUID();
            var commentId = UUID.randomUUID();
            seeder.seedUser(actor, "user" + index, ACCEPTED, BLOB_BASE_URL + "/avatars/" + actor + ".jpg");
            seeder.seedPost(postId, me, "caption " + index, BLOB_BASE_URL + "/posts/" + postId + ".jpg");
            seeder.seedComment(commentId, postId, actor, null, "preview " + index);
            seeder.seedNotification(NotificationType.POST_COMMENT, me, actor,
                    NotificationTarget.comment(postId, commentId), BASE.minusSeconds(index), false);
        }
        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistics.clear();
        var page = list(me, "?limit=20");
        var listStatements = statistics.getPrepareStatementCount();
        statistics.clear();
        list(me, "?limit=1");
        var smallListStatements = statistics.getPrepareStatementCount();
        statistics.clear();
        item(me, page.items().getFirst().id());
        var itemStatements = statistics.getPrepareStatementCount();
        statistics.clear();
        unreadCount(me);
        var countStatements = statistics.getPrepareStatementCount();

        assertThat(page.items()).hasSize(20).allSatisfy(item -> {
            assertThat(item.actor().username()).startsWith("user");
            assertThat(item.post().caption()).startsWith("caption");
            assertThat(item.preview()).startsWith("preview");
        });
        assertThat(listStatements).as("item page + unread count").isEqualTo(2);
        assertThat(smallListStatements).isEqualTo(listStatements);
        assertThat(itemStatements).isEqualTo(1);
        assertThat(countStatements).isEqualTo(1);
    }

    @Test
    void shouldLeaveAnItemThatMovedToTheTopForTheRefreshWithoutRepeatingIt() throws Exception {
        var postIds = new ArrayList<UUID>();
        for (var index = 0; index < 4; index++) {
            var postId = UUID.randomUUID();
            postIds.add(postId);
            seedPostLike(me, postId, BASE.minusSeconds(index), false);
        }
        var first = list(me, "?limit=2");

        seedPostLike(me, postIds.getLast(), BASE.plusSeconds(10), false);
        var second = list(me, "?limit=2&cursor=" + first.nextCursor());
        var refreshed = list(me, "?limit=2");

        assertThat(second.items()).hasSize(1);
        assertThat(second.items()).extracting(NotificationItemResponse::id)
                .doesNotContainAnyElementsOf(first.items().stream().map(NotificationItemResponse::id).toList());
        assertThat(refreshed.items().getFirst().post().postId()).isEqualTo(postIds.getLast());
        assertThat(refreshed.items().getFirst().actorCount()).isEqualTo(2);
    }

    @Test
    void shouldReturnOneItemOfTheCallerInTheListShape() throws Exception {
        var like = seedPostLike(me, UUID.randomUUID(), BASE, false);

        var single = item(me, groupId(like));

        assertThat(single).isEqualTo(list(me, "").items().getFirst());
    }

    @Test
    void shouldAnswerNotFoundForAnotherUsersItemAndForAnUnknownId() throws Exception {
        var othersLike = seedPostLike(someoneElse, UUID.randomUUID(), BASE, false);

        mockMvc.perform(get(PATH + "/" + groupId(othersLike)).with(user(me)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("notification_not_found"));
        mockMvc.perform(get(PATH + "/" + UUID.randomUUID()).with(user(me)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("notification_not_found"));
    }

    @Test
    void shouldAnswerBadRequestForAMalformedItemId() throws Exception {
        mockMvc.perform(get(PATH + "/not-a-uuid").with(user(me)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ApiErrorCode.VALIDATION_ERROR.name()));
    }

    @ParameterizedTest
    @MethodSource("invalidListParameters")
    void shouldAnswerBadRequestWithTheFeatureCodeOfAnInvalidParameter(String query, String errorCode)
            throws Exception {
        mockMvc.perform(get(PATH + query).with(user(me)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(errorCode));
    }

    static Stream<Arguments> invalidListParameters() {
        return Stream.of(
                Arguments.of("?cursor=not-a-cursor", "invalid_cursor"),
                Arguments.of("?cursor=", "invalid_cursor"),
                Arguments.of("?limit=0", "invalid_limit"),
                Arguments.of("?limit=51", "invalid_limit"),
                Arguments.of("?limit=ten", "invalid_limit"),
                Arguments.of("?filter=follows", "invalid_filter"),
                Arguments.of("?filter=LIKES", "invalid_filter"),
                Arguments.of("?filter=", "invalid_filter")
        );
    }

    @Test
    void shouldAnswer401WithoutJwt() throws Exception {
        for (var request : List.of(get(PATH), get(UNREAD_COUNT_PATH), get(PATH + "/" + UUID.randomUUID()))) {
            mockMvc.perform(request)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.errorCode").value(ApiErrorCode.INVALID_JWT.name()));
        }
    }

    private List<NotificationType> seedOneOfEachType() {
        var postId = UUID.randomUUID();
        var commentId = UUID.randomUUID();
        var collabId = UUID.randomUUID();
        var types = new ArrayList<NotificationType>();
        var offset = 0;
        for (var type : NotificationType.values()) {
            var target = switch (type) {
                case FOLLOW -> NotificationTarget.none();
                case POST_LIKE, POST_SHARE -> NotificationTarget.post(postId);
                case POST_COMMENT, COMMENT_LIKE -> NotificationTarget.comment(postId, commentId);
                case COMMENT_REPLY -> NotificationTarget.reply(postId, UUID.randomUUID(), commentId);
                case COLLAB_REQUEST, COLLAB_REQUEST_ACCEPTED, COLLAB_REQUEST_DECLINED ->
                        NotificationTarget.collab(collabId);
            };
            seeder.seedNotification(type, me, UUID.randomUUID(), target, BASE.minusSeconds(offset++), false);
            types.add(type);
        }
        return types;
    }

    private List<NotificationType> typesListed(String filter) throws Exception {
        return list(me, "?filter=" + filter).items().stream().map(NotificationItemResponse::type).toList();
    }

    private UUID seedPostLike(UUID recipientId, UUID postId, Instant createdAt, boolean read) {
        return seeder.seedNotification(NotificationType.POST_LIKE, recipientId, UUID.randomUUID(),
                NotificationTarget.post(postId), createdAt.truncatedTo(ChronoUnit.MICROS), read);
    }

    private UUID seedPostLike(UUID recipientId, UUID postId, UUID actorId, Instant createdAt) {
        return seeder.seedNotification(NotificationType.POST_LIKE, recipientId, actorId,
                NotificationTarget.post(postId), createdAt, false);
    }

    private UUID seedFollow(UUID recipientId, Instant createdAt, boolean read) {
        return seeder.seedNotification(NotificationType.FOLLOW, recipientId, UUID.randomUUID(),
                NotificationTarget.none(), createdAt, read);
    }

    private UUID groupId(UUID notificationId) {
        return seeder.groupOf(notificationId).id();
    }

    private NotificationPageResponse list(UUID userId, String query) throws Exception {
        return read(get(PATH + query).with(user(userId)), NotificationPageResponse.class);
    }

    private NotificationItemResponse item(UUID userId, UUID notificationId) throws Exception {
        return read(get(PATH + "/" + notificationId).with(user(userId)), NotificationItemResponse.class);
    }

    private long unreadCount(UUID userId) throws Exception {
        return read(get(UNREAD_COUNT_PATH).with(user(userId)), UnreadCountResponse.class).unreadCount();
    }

    private <T> T read(MockHttpServletRequestBuilder request, Class<T> type) throws Exception {
        var body = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return jsonMapper.fromJson(body, type);
    }

    private static RequestPostProcessor user(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()));
    }
}
