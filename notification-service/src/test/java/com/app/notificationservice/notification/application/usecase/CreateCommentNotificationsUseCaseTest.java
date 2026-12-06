package com.app.notificationservice.notification.application.usecase;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.content.application.repository.CommentReadModelRepository;
import com.app.notificationservice.content.application.repository.PostReadModelRepository;
import com.app.notificationservice.content.domain.model.CommentReadModel;
import com.app.notificationservice.content.domain.model.PostReadModel;
import com.app.notificationservice.notification.application.commands.CreateCommentNotificationsCommand;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.ProjectionNotReadyException;
import com.app.notificationservice.notification.domain.model.Notification;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.testutil.NotificationUseCaseTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreateCommentNotificationsUseCaseTest {

    private static final UUID POST_ID = UUID.randomUUID();
    private static final UUID POST_OWNER_ID = UUID.randomUUID();
    private static final UUID COMMENT_ID = UUID.randomUUID();
    private static final UUID REPLIED_COMMENT_ID = UUID.randomUUID();
    private static final UUID REPLIED_AUTHOR_ID = UUID.randomUUID();
    private static final UUID COMMENTER_ID = UUID.randomUUID();

    @Mock
    private PostReadModelRepository postReadModelRepository;
    @Mock
    private CommentReadModelRepository commentReadModelRepository;

    private NotificationUseCaseTestSupport support;
    private CreateCommentNotificationsUseCase useCase;

    @BeforeEach
    void setUp() {
        support = new NotificationUseCaseTestSupport();
        useCase = new CreateCommentNotificationsUseCase(
                postReadModelRepository, commentReadModelRepository, support.createNotificationUseCase);
        givenOwnComment(false);
    }

    @Test
    void shouldNotifyThePostOwnerAboutATopLevelComment() {
        givenPost(false);

        useCase.create(command(COMMENTER_ID, null));

        assertThat(support.insertedNotifications()).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(NotificationType.POST_COMMENT);
            assertThat(notification.recipientId().value()).isEqualTo(POST_OWNER_ID);
            assertThat(notification.actorId().value()).isEqualTo(COMMENTER_ID);
            assertThat(notification.target()).isEqualTo(NotificationTarget.comment(POST_ID, COMMENT_ID));
        });
    }

    @Test
    void shouldNotifyTheRepliedAuthorWithAReplyAndThePostOwnerWithAComment() {
        givenPost(false);
        givenRepliedComment(REPLIED_AUTHOR_ID, false);

        useCase.create(command(COMMENTER_ID, REPLIED_COMMENT_ID));

        assertThat(support.insertedNotifications())
                .extracting(Notification::type, notification -> notification.recipientId().value())
                .containsExactly(
                        tuple(NotificationType.COMMENT_REPLY, REPLIED_AUTHOR_ID),
                        tuple(NotificationType.POST_COMMENT, POST_OWNER_ID));
        assertThat(support.insertedNotifications())
                .extracting(Notification::target, notification -> notification.groupKey().value())
                .containsExactly(
                        tuple(NotificationTarget.reply(POST_ID, COMMENT_ID, REPLIED_COMMENT_ID),
                                "comment:%s".formatted(REPLIED_COMMENT_ID)),
                        tuple(NotificationTarget.comment(POST_ID, COMMENT_ID), "post:%s".formatted(POST_ID)));
    }

    @Test
    void shouldNotNotifyThePostOwnerTwiceWhenTheyWroteTheRepliedComment() {
        givenPost(false);
        givenRepliedComment(POST_OWNER_ID, false);

        useCase.create(command(COMMENTER_ID, REPLIED_COMMENT_ID));

        assertThat(support.insertedNotifications()).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(NotificationType.COMMENT_REPLY);
            assertThat(notification.recipientId().value()).isEqualTo(POST_OWNER_ID);
        });
    }

    @Test
    void shouldOnlyNotifyTheRepliedAuthorWhenThePostOwnerReplies() {
        givenPost(false);
        givenRepliedComment(REPLIED_AUTHOR_ID, false);

        useCase.create(command(POST_OWNER_ID, REPLIED_COMMENT_ID));

        assertThat(support.insertedNotifications()).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(NotificationType.COMMENT_REPLY);
            assertThat(notification.recipientId().value()).isEqualTo(REPLIED_AUTHOR_ID);
        });
    }

    @Test
    void shouldOnlyNotifyThePostOwnerWhenTheAuthorRepliesToThemselves() {
        givenPost(false);
        givenRepliedComment(COMMENTER_ID, false);

        useCase.create(command(COMMENTER_ID, REPLIED_COMMENT_ID));

        assertThat(support.insertedNotifications()).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(NotificationType.POST_COMMENT);
            assertThat(notification.recipientId().value()).isEqualTo(POST_OWNER_ID);
        });
    }

    @Test
    void shouldSkipTheReplyWhenTheRepliedCommentIsDeleted() {
        givenPost(false);
        givenRepliedComment(REPLIED_AUTHOR_ID, true);

        useCase.create(command(COMMENTER_ID, REPLIED_COMMENT_ID));

        assertThat(support.insertedNotifications()).singleElement()
                .satisfies(notification -> assertThat(notification.type()).isEqualTo(NotificationType.POST_COMMENT));
    }

    @Test
    void shouldSkipThePostCommentWhenThePostIsDeleted() {
        givenPost(true);

        useCase.create(command(COMMENTER_ID, null));

        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldSkipEveryNotificationOfAReplyOnADeletedPost() {
        givenPost(true);

        useCase.create(command(COMMENTER_ID, REPLIED_COMMENT_ID));

        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldSkipEveryNotificationWhenTheCommentItselfIsAlreadyDeleted() {
        givenOwnComment(true);

        useCase.create(command(COMMENTER_ID, REPLIED_COMMENT_ID));

        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldAskForARetryWhenTheCommentItselfIsNotProjectedYet() {
        when(commentReadModelRepository.findById(COMMENT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.create(command(COMMENTER_ID, null)))
                .isInstanceOf(ProjectionNotReadyException.class);
        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldSkipABlockedPostOwner() {
        givenPost(false);
        support.givenBlocked(COMMENTER_ID, POST_OWNER_ID);

        useCase.create(command(COMMENTER_ID, null));

        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldAskForARetryWhenThePostOrTheRepliedCommentIsNotProjectedYet() {
        when(postReadModelRepository.findById(POST_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> useCase.create(command(COMMENTER_ID, null)))
                .isInstanceOf(ProjectionNotReadyException.class);

        givenPost(false);
        when(commentReadModelRepository.findById(REPLIED_COMMENT_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> useCase.create(command(COMMENTER_ID, REPLIED_COMMENT_ID)))
                .isInstanceOf(ProjectionNotReadyException.class);

        assertThat(support.insertedNotifications()).isEmpty();
    }

    private void givenPost(boolean deleted) {
        when(postReadModelRepository.findById(POST_ID))
                .thenReturn(Optional.of(new PostReadModel(POST_ID, POST_OWNER_ID, deleted)));
    }

    private void givenOwnComment(boolean deleted) {
        when(commentReadModelRepository.findById(COMMENT_ID))
                .thenReturn(Optional.of(new CommentReadModel(COMMENT_ID, POST_ID, COMMENTER_ID, null, deleted)));
    }

    private void givenRepliedComment(UUID authorId, boolean deleted) {
        when(commentReadModelRepository.findById(REPLIED_COMMENT_ID))
                .thenReturn(Optional.of(new CommentReadModel(REPLIED_COMMENT_ID, POST_ID, authorId, null, deleted)));
    }

    private static CreateCommentNotificationsCommand command(UUID authorId, UUID replyTo) {
        return new CreateCommentNotificationsCommand(UUID.randomUUID(), UUID.randomUUID(), Instant.now(), COMMENT_ID,
                POST_ID, authorId, replyTo);
    }
}
