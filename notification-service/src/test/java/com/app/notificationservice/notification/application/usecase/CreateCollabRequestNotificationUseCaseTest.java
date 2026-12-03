package com.app.notificationservice.notification.application.usecase;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.content.application.repository.CollabReadModelRepository;
import com.app.notificationservice.content.domain.model.CollabReadModel;
import com.app.notificationservice.notification.application.commands.CreateCollabRequestNotificationCommand;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.ProjectionNotReadyException;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.testutil.NotificationUseCaseTestSupport;
import com.app.notificationservice.user.domain.model.UserAccountStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreateCollabRequestNotificationUseCaseTest {

    private static final UUID COLLAB_ID = UUID.randomUUID();
    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final UUID REQUESTER_ID = UUID.randomUUID();

    @Mock
    private CollabReadModelRepository collabReadModelRepository;

    private NotificationUseCaseTestSupport support;
    private CreateCollabRequestNotificationUseCase useCase;

    @BeforeEach
    void setUp() {
        support = new NotificationUseCaseTestSupport();
        useCase = new CreateCollabRequestNotificationUseCase(
                collabReadModelRepository, support.createNotificationUseCase);
    }

    @Test
    void shouldNotifyTheCollabOwnerFromTheRequester() {
        givenCollab(OWNER_ID, false);

        assertThat(useCase.create(command())).isTrue();

        assertThat(support.insertedNotifications()).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(NotificationType.COLLAB_REQUEST);
            assertThat(notification.recipientId().value()).isEqualTo(OWNER_ID);
            assertThat(notification.actorId().value()).isEqualTo(REQUESTER_ID);
            assertThat(notification.target()).isEqualTo(NotificationTarget.collab(COLLAB_ID));
        });
    }

    @Test
    void shouldSkipABlockedPair() {
        givenCollab(OWNER_ID, false);
        support.givenBlocked(REQUESTER_ID, OWNER_ID);
        assertThat(useCase.create(command())).isFalse();

        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldSkipAnInactiveOwner() {
        givenCollab(OWNER_ID, false);
        support.givenStatus(OWNER_ID, UserAccountStatus.BANNED);

        assertThat(useCase.create(command())).isFalse();
        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldSkipADeletedCollabIncludingATombstoneWithoutOwner() {
        givenCollab(OWNER_ID, true);
        assertThat(useCase.create(command())).isFalse();

        givenCollab(null, true);
        assertThat(useCase.create(command())).isFalse();

        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldAskForARetryWhenTheCollabIsNotProjectedYet() {
        when(collabReadModelRepository.findById(COLLAB_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.create(command())).isInstanceOf(ProjectionNotReadyException.class);
    }

    private void givenCollab(UUID ownerId, boolean deleted) {
        when(collabReadModelRepository.findById(COLLAB_ID))
                .thenReturn(Optional.of(new CollabReadModel(COLLAB_ID, ownerId, deleted)));
    }

    private static CreateCollabRequestNotificationCommand command() {
        return new CreateCollabRequestNotificationCommand(UUID.randomUUID(), UUID.randomUUID(), Instant.now(),
                COLLAB_ID, REQUESTER_ID);
    }
}
