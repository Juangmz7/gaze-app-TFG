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
import com.app.notificationservice.notification.application.commands.CreateCommentLikeNotificationCommand;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.ProjectionNotReadyException;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.testutil.NotificationUseCaseTestSupport;
import com.app.notificationservice.user.domain.model.UserAccountStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreateCommentLikeNotificationUseCaseTest {

    private static final UUID COMMENT_ID = UUID.randomUUID();
    private static final UUID POST_ID = UUID.randomUUID();
    private static final UUID AUTHOR_ID = UUID.randomUUID();
    private static final UUID LIKER_ID = UUID.randomUUID();

    @Mock
    private CommentReadModelRepository commentReadModelRepository;
    @Mock
    private PostReadModelRepository postReadModelRepository;

    private NotificationUseCaseTestSupport support;
    private CreateCommentLikeNotificationUseCase useCase;

    @BeforeEach
    void setUp() {
        support = new NotificationUseCaseTestSupport();
        useCase = new CreateCommentLikeNotificationUseCase(
                commentReadModelRepository, postReadModelRepository, support.createNotificationUseCase);
    }

    @Test
    void shouldNotifyTheCommentAuthorAboutTheCommentAndItsPost() {
        givenComment(false);

        assertThat(useCase.create(command(LIKER_ID))).isTrue();

        assertThat(support.insertedNotifications()).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(NotificationType.COMMENT_LIKE);
            assertThat(notification.recipientId().value()).isEqualTo(AUTHOR_ID);
            assertThat(notification.actorId().value()).isEqualTo(LIKER_ID);
            assertThat(notification.target()).isEqualTo(NotificationTarget.comment(POST_ID, COMMENT_ID));
        });
    }

    @Test
    void shouldSkipSelfAndAnInactiveRecipient() {
        givenComment(false);
        assertThat(useCase.create(command(AUTHOR_ID))).isFalse();

        support.givenStatus(AUTHOR_ID, UserAccountStatus.BANNED);
        assertThat(useCase.create(command(LIKER_ID))).isFalse();

        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldSkipABlockedPair() {
        givenComment(false);
        support.givenBlocked(LIKER_ID, AUTHOR_ID);

        assertThat(useCase.create(command(LIKER_ID))).isFalse();
        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldSkipADeletedComment() {
        givenComment(true);

        assertThat(useCase.create(command(LIKER_ID))).isFalse();
        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldSkipALikeOnACommentWhosePostIsDeleted() {
        givenComment(false);
        when(postReadModelRepository.findById(POST_ID))
                .thenReturn(Optional.of(new PostReadModel(POST_ID, UUID.randomUUID(), true)));

        assertThat(useCase.create(command(LIKER_ID))).isFalse();
        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldNotifyWhenThePostRowIsMissingBecauseTheCommentProvesThePostExisted() {
        givenComment(false);
        when(postReadModelRepository.findById(POST_ID)).thenReturn(Optional.empty());

        assertThat(useCase.create(command(LIKER_ID))).isTrue();
        assertThat(support.insertedNotifications()).hasSize(1);
    }

    @Test
    void shouldAskForARetryWhenTheCommentIsNotProjectedYet() {
        when(commentReadModelRepository.findById(COMMENT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.create(command(LIKER_ID))).isInstanceOf(ProjectionNotReadyException.class);
    }

    private void givenComment(boolean deleted) {
        when(commentReadModelRepository.findById(COMMENT_ID))
                .thenReturn(Optional.of(new CommentReadModel(COMMENT_ID, POST_ID, AUTHOR_ID, null, deleted)));
    }

    private static CreateCommentLikeNotificationCommand command(UUID likerId) {
        return new CreateCommentLikeNotificationCommand(UUID.randomUUID(), UUID.randomUUID(), Instant.now(),
                COMMENT_ID, likerId);
    }
}
