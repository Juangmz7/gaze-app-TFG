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
import static com.app.notificationservice.push.testutil.PushDeliveryViewMother.NOTIFICATION_ID;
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
    void shouldOnlyIncludeTheDataKeysThatArePresent() {
        assertThat(renderer.render(PushDeliveryViewMother.of(NotificationType.FOLLOW)).data())
                .containsOnly(
                        entry("notificationId", NOTIFICATION_ID.toString()),
                        entry("type", "FOLLOW"),
                        entry("actorId", ACTOR_ID.toString()));
        assertThat(renderer.render(PushDeliveryViewMother.of(NotificationType.COMMENT_REPLY)).data())
                .containsOnly(
                        entry("notificationId", NOTIFICATION_ID.toString()),
                        entry("type", "COMMENT_REPLY"),
                        entry("actorId", ACTOR_ID.toString()),
                        entry("postId", POST_ID.toString()),
                        entry("commentId", COMMENT_ID.toString()));
        assertThat(renderer.render(PushDeliveryViewMother.of(NotificationType.COLLAB_REQUEST)).data())
                .containsOnlyKeys("notificationId", "type", "actorId", "collabId")
                .containsEntry("collabId", COLLAB_ID.toString());
    }

    @Test
    void shouldUseTheRecipientsUnreadCountAsBadge() {
        assertThat(renderer.render(PushDeliveryViewMother.postLike()).badge())
                .isEqualTo((int) PushDeliveryViewMother.UNREAD_COUNT);
    }

    @Test
    void shouldGroupPushesByTheirTarget() {
        assertThat(renderer.render(PushDeliveryViewMother.of(NotificationType.FOLLOW)).collapseKey())
                .isEqualTo("user:" + ACTOR_ID);
        assertThat(renderer.render(PushDeliveryViewMother.of(NotificationType.COMMENT_LIKE)).collapseKey())
                .isEqualTo("post:" + POST_ID);
        assertThat(renderer.render(PushDeliveryViewMother.of(NotificationType.POST_SHARE)).collapseKey())
                .isEqualTo("post:" + POST_ID);
        assertThat(renderer.render(PushDeliveryViewMother.of(NotificationType.COLLAB_REQUEST_DECLINED)).collapseKey())
                .isEqualTo("collab:" + COLLAB_ID);
    }

    @Test
    void shouldNeverPutUrlsOrEmailsInThePayload() {
        var rendered = renderer.render(PushDeliveryViewMother.of(NotificationType.POST_COMMENT));

        assertThat(rendered.data().values()).noneMatch(value -> value.contains("http") || value.contains("@"));
    }
}
