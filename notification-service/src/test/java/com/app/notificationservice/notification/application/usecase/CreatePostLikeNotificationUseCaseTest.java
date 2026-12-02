package com.app.notificationservice.notification.application.usecase;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.content.application.repository.PostReadModelRepository;
import com.app.notificationservice.content.domain.model.PostReadModel;
import com.app.notificationservice.notification.application.commands.CreatePostLikeNotificationCommand;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.ProjectionNotReadyException;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.testutil.NotificationUseCaseTestSupport;
import com.app.notificationservice.user.domain.model.UserAccountStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreatePostLikeNotificationUseCaseTest {

    private static final UUID POST_ID = UUID.randomUUID();
    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final UUID LIKER_ID = UUID.randomUUID();

    @Mock
    private PostReadModelRepository postReadModelRepository;

    private NotificationUseCaseTestSupport support;
    private CreatePostLikeNotificationUseCase useCase;

    @BeforeEach
    void setUp() {
        support = new NotificationUseCaseTestSupport();
        useCase = new CreatePostLikeNotificationUseCase(postReadModelRepository, support.createNotificationUseCase);
    }

    @Test
    void shouldNotifyThePostOwnerFromTheLiker() {
        givenPost(false);

        assertThat(useCase.create(command(LIKER_ID))).isTrue();

        assertThat(support.insertedNotifications()).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(NotificationType.POST_LIKE);
            assertThat(notification.recipientId().value()).isEqualTo(OWNER_ID);
            assertThat(notification.actorId().value()).isEqualTo(LIKER_ID);
            assertThat(notification.target()).isEqualTo(NotificationTarget.post(POST_ID));
        });
    }

    @Test
    void shouldSkipTheOwnerLikingTheirOwnPost() {
        givenPost(false);

        assertThat(useCase.create(command(OWNER_ID))).isFalse();
        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldSkipABlockedPair() {
        givenPost(false);
        support.givenBlocked(LIKER_ID, OWNER_ID);

        assertThat(useCase.create(command(LIKER_ID))).isFalse();
        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldSkipAnInactiveRecipient() {
        givenPost(false);
        support.givenStatus(OWNER_ID, UserAccountStatus.BANNED);

        assertThat(useCase.create(command(LIKER_ID))).isFalse();
        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldSkipADeletedPost() {
        givenPost(true);

        assertThat(useCase.create(command(LIKER_ID))).isFalse();
        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldAskForARetryWhenThePostIsNotProjectedYet() {
        when(postReadModelRepository.findById(POST_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.create(command(LIKER_ID))).isInstanceOf(ProjectionNotReadyException.class);
        assertThat(support.insertedNotifications()).isEmpty();
    }

    private void givenPost(boolean deleted) {
        when(postReadModelRepository.findById(POST_ID))
                .thenReturn(Optional.of(new PostReadModel(POST_ID, OWNER_ID, deleted)));
    }

    private static CreatePostLikeNotificationCommand command(UUID likerId) {
        return new CreatePostLikeNotificationCommand(UUID.randomUUID(), UUID.randomUUID(), Instant.now(), POST_ID,
                likerId);
    }
}
