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
import com.app.notificationservice.notification.application.commands.CreateCollabRequestAnsweredNotificationCommand;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.ProjectionNotReadyException;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.notification.testutil.NotificationUseCaseTestSupport;
import com.app.notificationservice.user.domain.model.UserAccountStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreateCollabRequestAnsweredNotificationUseCaseTest {

    private static final UUID COLLAB_ID = UUID.randomUUID();
    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final UUID REQUESTER_ID = UUID.randomUUID();

    @Mock
    private CollabReadModelRepository collabReadModelRepository;

    private NotificationUseCaseTestSupport support;
    private CreateCollabRequestAnsweredNotificationUseCase useCase;

    @BeforeEach
    void setUp() {
        support = new NotificationUseCaseTestSupport();
        useCase = new CreateCollabRequestAnsweredNotificationUseCase(
                collabReadModelRepository, support.createNotificationUseCase);
    }

    @Test
    void shouldTellTheRequesterTheRequestWasAccepted() {
        givenCollab(false);

        assertThat(useCase.create(command(true))).isTrue();

        assertThat(support.insertedNotifications()).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(NotificationType.COLLAB_REQUEST_ACCEPTED);
            assertThat(notification.recipientId().value()).isEqualTo(REQUESTER_ID);
            assertThat(notification.actorId().value()).isEqualTo(OWNER_ID);
            assertThat(notification.target()).isEqualTo(NotificationTarget.collab(COLLAB_ID));
        });
    }

    @Test
    void shouldTellTheRequesterTheRequestWasDeclined() {
        givenCollab(false);

        assertThat(useCase.create(command(false))).isTrue();

        assertThat(support.insertedNotifications()).singleElement()
                .satisfies(notification -> assertThat(notification.type())
                        .isEqualTo(NotificationType.COLLAB_REQUEST_DECLINED));
    }

    @Test
    void shouldSkipABlockedPairOrADeletedCollab() {
        givenCollab(false);
        support.givenBlocked(OWNER_ID, REQUESTER_ID);
        assertThat(useCase.create(command(true))).isFalse();

        givenCollab(true);
        assertThat(useCase.create(command(true))).isFalse();

        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldSkipAnInactiveRequester() {
        givenCollab(false);
        support.givenStatus(REQUESTER_ID, UserAccountStatus.DELETED);

        assertThat(useCase.create(command(false))).isFalse();
        assertThat(support.insertedNotifications()).isEmpty();
    }

    @Test
    void shouldAskForARetryWhenTheCollabIsNotProjectedYet() {
        when(collabReadModelRepository.findById(COLLAB_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.create(command(true))).isInstanceOf(ProjectionNotReadyException.class);
    }

    private void givenCollab(boolean deleted) {
        when(collabReadModelRepository.findById(COLLAB_ID))
                .thenReturn(Optional.of(new CollabReadModel(COLLAB_ID, OWNER_ID, deleted)));
    }

    private static CreateCollabRequestAnsweredNotificationCommand command(boolean accepted) {
        return new CreateCollabRequestAnsweredNotificationCommand(UUID.randomUUID(), UUID.randomUUID(), Instant.now(),
                COLLAB_ID, REQUESTER_ID, OWNER_ID, accepted);
    }
}
