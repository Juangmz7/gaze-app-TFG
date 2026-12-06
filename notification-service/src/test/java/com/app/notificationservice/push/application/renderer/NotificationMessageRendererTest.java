package com.app.notificationservice.push.application.renderer;

import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.push.testutil.PushDeliveryViewMother;

import static com.app.notificationservice.push.testutil.PushDeliveryViewMother.ACTOR_ID;
import static com.app.notificationservice.push.testutil.PushDeliveryViewMother.COLLAB_ID;
import static com.app.notificationservice.push.testutil.PushDeliveryViewMother.COMMENT_ID;
import static com.app.notificationservice.push.testutil.PushDeliveryViewMother.GROUP_ID;
import static com.app.notificationservice.push.testutil.PushDeliveryViewMother.LAST_ACTIVITY_AT;
import static com.app.notificationservice.push.testutil.PushDeliveryViewMother.POST_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

class NotificationMessageRendererTest {

    private final NotificationMessageRenderer renderer = new NotificationMessageRenderer();

    static Stream<Arguments> textsByType() {
        return Stream.of(
                Arguments.of(NotificationType.FOLLOW, "New follower", "alice started following you"),
                Arguments.of(NotificationType.POST_LIKE, "New like", "alice liked your post"),
                Arguments.of(NotificationType.POST_COMMENT, "New comment", "alice commented: Lovely light"),
                Arguments.of(NotificationType.COMMENT_REPLY, "New reply",
                        "alice replied to your comment: Lovely light"),
                Arguments.of(NotificationType.COMMENT_LIKE, "New like", "alice liked your comment: Lovely light"),
                Arguments.of(NotificationType.POST_SHARE, "New repost", "alice reposted your post"),
                Arguments.of(NotificationType.COLLAB_REQUEST, "Collaboration request",
                        "alice wants to join Night walks"),
                Arguments.of(NotificationType.COLLAB_REQUEST_ACCEPTED, "Request accepted",
                        "alice accepted your request to join Night walks"),
                Arguments.of(NotificationType.COLLAB_REQUEST_DECLINED, "Request declined",
                        "alice declined your request to join Night walks")
        );
    }

    static Stream<Arguments> groupedTexts() {
        return Stream.of(
                Arguments.of(NotificationType.FOLLOW, "New followers",
                        "alice and bob started following you", "alice and 4 others started following you"),
                Arguments.of(NotificationType.POST_LIKE, "New likes",
                        "alice and bob liked your post", "alice and 4 others liked your post"),
                Arguments.of(NotificationType.POST_COMMENT, "New comments",
                        "alice and bob commented: Lovely light", "alice and 4 others commented: Lovely light"),
                Arguments.of(NotificationType.COMMENT_REPLY, "New replies",
                        "alice and bob replied to your comment: Lovely light",
                        "alice and 4 others replied to your comment: Lovely light"),
                Arguments.of(NotificationType.COMMENT_LIKE, "New likes",
                        "alice and bob liked your comment: Lovely light",
                        "alice and 4 others liked your comment: Lovely light"),
                Arguments.of(NotificationType.POST_SHARE, "New reposts",
                        "alice and bob reposted your post", "alice and 4 others reposted your post")
        );
    }

    @ParameterizedTest
    @MethodSource("groupedTexts")
    void shouldNameBothActorsOfAnItemOfTwo(NotificationType type, String title, String twoActors, String many) {
        var rendered = renderer.render(PushDeliveryViewMother.withActors(type, 2, "alice", "bob"));

        assertThat(rendered.title()).isEqualTo(title);
        assertThat(rendered.body()).isEqualTo(twoActors);
    }

    @ParameterizedTest
    @MethodSource("groupedTexts")
    void shouldCountTheOtherActorsOfAnItemOfThreeOrMore(NotificationType type, String title, String twoActors,
                                                        String many) {
        var rendered = renderer.render(PushDeliveryViewMother.withActors(type, 5, "alice", null));

        assertThat(rendered.title()).isEqualTo(title);
        assertThat(rendered.body()).isEqualTo(many);
    }

    @Test
    void shouldCoverEveryGroupedType() {
        assertThat(groupedTexts().map(arguments -> arguments.get()[0])).containsExactlyInAnyOrder(
                Stream.of(NotificationType.values()).filter(NotificationType::grouped).toArray());
    }

    @Test
    void shouldSayTwoOthersForThreeActors() {
        var rendered = renderer.render(PushDeliveryViewMother.withActors(NotificationType.POST_LIKE, 3, "carol",
                "ignored"));

        assertThat(rendered.body()).isEqualTo("carol and 2 others liked your post");
    }

    @Test
    void shouldCountTheOtherActorWhenTheirNameIsUnknown() {
        var rendered = renderer.render(PushDeliveryViewMother.withActors(NotificationType.POST_LIKE, 2, "alice",
                null));

        assertThat(rendered.body()).isEqualTo("alice and 1 other liked your post");
    }

    @Test
    void shouldFallBackToSomeoneForAnUnknownLatestActorOfAGroup() {
        var rendered = renderer.render(PushDeliveryViewMother.withActors(NotificationType.POST_LIKE, 4, null, null));

        assertThat(rendered.body()).isEqualTo("Someone and 3 others liked your post");
    }

    @ParameterizedTest
    @MethodSource("textsByType")
    void shouldRenderTheTitleAndBodyOfEveryType(NotificationType type, String title, String body) {
        var rendered = renderer.render(PushDeliveryViewMother.of(type));

        assertThat(rendered.title()).isEqualTo(title);
        assertThat(rendered.body()).isEqualTo(body);
    }

    @Test
    void shouldCoverEveryNotificationType() {
        assertThat(textsByType().map(arguments -> arguments.get()[0]))
                .containsExactlyInAnyOrder((Object[]) NotificationType.values());
    }

    @ParameterizedTest
    @EnumSource(NotificationType.class)
    void shouldFallBackToSomeoneWhenTheActorIsNotProjected(NotificationType type) {
        var rendered = renderer.render(PushDeliveryViewMother.withDisplay(type, null, "Lovely light", "Night walks"));

        assertThat(rendered.body()).startsWith(NotificationMessageRenderer.UNKNOWN_ACTOR + " ");
    }

    @Test
    void shouldTruncateLongPreviewsAndTitlesWithAnEllipsis() {
        var longText = "word ".repeat(60);

        var comment = renderer.render(
                PushDeliveryViewMother.withDisplay(NotificationType.POST_COMMENT, "alice", longText, null));
        var collab = renderer.render(
                PushDeliveryViewMother.withDisplay(NotificationType.COLLAB_REQUEST, "alice", null, longText));

        var preview = comment.body().substring("alice commented: ".length());
        assertThat(preview.codePointCount(0, preview.length()))
                .isLessThanOrEqualTo(NotificationMessageRenderer.MAX_TEXT_LENGTH);
        assertThat(preview).endsWith("…");
        var title = collab.body().substring("alice wants to join ".length());
        assertThat(title.codePointCount(0, title.length()))
                .isLessThanOrEqualTo(NotificationMessageRenderer.MAX_TEXT_LENGTH);
        assertThat(title).endsWith("…");
    }

    @Test
    void shouldTruncateByCodePointsWithoutSplittingAnEmoji() {
        var emojis = "😀".repeat(150);

        var truncated = NotificationMessageRenderer.truncate(emojis);

        assertThat(truncated.codePointCount(0, truncated.length()))
                .isEqualTo(NotificationMessageRenderer.MAX_TEXT_LENGTH);
        assertThat(truncated).isEqualTo("😀".repeat(99) + "…");
    }

    @Test
    void shouldKeepAShortTextAsIs() {
        assertThat(NotificationMessageRenderer.truncate("Lovely light")).isEqualTo("Lovely light");
        assertThat(NotificationMessageRenderer.truncate("x".repeat(100))).isEqualTo("x".repeat(100));
    }

    @Test
    void shouldRenderWithoutThePreviewOrTitleWhenTheReadModelHasNone() {
        assertThat(renderer.render(PushDeliveryViewMother.withDisplay(NotificationType.POST_COMMENT, "alice", null,
                null)).body()).isEqualTo("alice commented on your post");
        assertThat(renderer.render(PushDeliveryViewMother.withDisplay(NotificationType.COMMENT_REPLY, "alice", " ",
                null)).body()).isEqualTo("alice replied to your comment");
        assertThat(renderer.render(PushDeliveryViewMother.withDisplay(NotificationType.COMMENT_LIKE, "alice", null,
                null)).body()).isEqualTo("alice liked your comment");
        assertThat(renderer.render(PushDeliveryViewMother.withDisplay(NotificationType.COLLAB_REQUEST, "alice", null,
                null)).body()).isEqualTo("alice wants to join your collab");
        assertThat(renderer.render(PushDeliveryViewMother.withDisplay(NotificationType.COLLAB_REQUEST_ACCEPTED,
                "alice", null, null)).body()).isEqualTo("alice accepted your request to join the collab");
    }

    @Test
    void shouldCarryTheItemIdAsNotificationIdAndOnlyThePresentKeys() {
        assertThat(renderer.render(PushDeliveryViewMother.of(NotificationType.FOLLOW)).data())
                .containsOnly(
                        entry("notificationId", GROUP_ID.toString()),
                        entry("type", "FOLLOW"),
                        entry("category", "other"),
                        entry("actorId", ACTOR_ID.toString()),
                        entry("actorCount", "1"),
                        entry("lastActivityAt", "2026-12-03T09:59:58.123456Z"));
        assertThat(renderer.render(PushDeliveryViewMother.withActors(NotificationType.POST_LIKE, 5, "alice", null))
                .data())
                .containsOnly(
                        entry("notificationId", GROUP_ID.toString()),
                        entry("type", "POST_LIKE"),
                        entry("category", "likes"),
                        entry("actorId", ACTOR_ID.toString()),
                        entry("actorCount", "5"),
                        entry("postId", POST_ID.toString()),
                        entry("lastActivityAt", LAST_ACTIVITY_AT.toString()));
        assertThat(renderer.render(PushDeliveryViewMother.of(NotificationType.COMMENT_REPLY)).data())
                .containsOnly(
                        entry("notificationId", GROUP_ID.toString()),
                        entry("type", "COMMENT_REPLY"),
                        entry("category", "comments"),
                        entry("actorId", ACTOR_ID.toString()),
                        entry("actorCount", "1"),
                        entry("postId", POST_ID.toString()),
                        entry("commentId", COMMENT_ID.toString()),
                        entry("lastActivityAt", LAST_ACTIVITY_AT.toString()));
        assertThat(renderer.render(PushDeliveryViewMother.of(NotificationType.COLLAB_REQUEST)).data())
                .containsOnlyKeys("notificationId", "type", "category", "actorId", "actorCount", "collabId",
                        "lastActivityAt")
                .containsEntry("category", "collaborations")
                .containsEntry("collabId", COLLAB_ID.toString());
    }

    @ParameterizedTest
    @EnumSource(NotificationType.class)
    void shouldCarryTheTargetsOfEachTypeOnly(NotificationType type) {
        var view = PushDeliveryViewMother.of(type);

        var data = renderer.render(view).data();

        assertThat(data.containsKey("postId")).isEqualTo(view.postId() != null);
        assertThat(data.containsKey("commentId")).isEqualTo(view.commentId() != null);
        assertThat(data.containsKey("collabId")).isEqualTo(view.collabId() != null);
        assertThat(data).containsEntry("notificationId", GROUP_ID.toString()).containsEntry("type", type.name());
    }

    @Test
    void shouldUseTheRecipientsUnreadCountAsBadge() {
        assertThat(renderer.render(PushDeliveryViewMother.postLike()).badge())
                .isEqualTo((int) PushDeliveryViewMother.UNREAD_COUNT);
    }

    @ParameterizedTest
    @EnumSource(NotificationType.class)
    void shouldUseTheInboxItemAsCollapseKeyWhateverTheActorCount(NotificationType type) {
        assertThat(renderer.render(PushDeliveryViewMother.of(type)).collapseKey()).isEqualTo("group:" + GROUP_ID);
        assertThat(renderer.render(PushDeliveryViewMother.withActors(type, 7, "alice", null)).collapseKey())
                .isEqualTo("group:" + GROUP_ID);
    }

    @Test
    void shouldNeverPutUrlsOrEmailsInThePayload() {
        var rendered = renderer.render(PushDeliveryViewMother.withActors(NotificationType.POST_COMMENT, 3, "alice",
                null));

        assertThat(rendered.data().values()).noneMatch(value -> value.contains("http") || value.contains("@"));
    }
}
