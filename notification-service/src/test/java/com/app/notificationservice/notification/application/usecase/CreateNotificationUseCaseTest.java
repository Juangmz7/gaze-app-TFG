package com.app.notificationservice.notification.application.usecase;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import com.app.notificationservice.notification.application.commands.CreateNotificationCommand;
import com.app.notificationservice.notification.application.repository.NotificationRepository;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.events.NotificationCreatedDomainEvent;
import com.app.notificationservice.notification.domain.model.Notification;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.user.application.repository.BlockReadModelRepository;
import com.app.notificationservice.user.application.repository.UserReadModelRepository;
import com.app.notificationservice.user.domain.model.UserAccountStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreateNotificationUseCaseTest {

    private static final UUID EVENT_ID = UUID.randomUUID();
    private static final UUID CORRELATION_ID = UUID.randomUUID();
    private static final UUID RECIPIENT_ID = UUID.randomUUID();
    private static final UUID ACTOR_ID = UUID.randomUUID();
    private static final UUID POST_ID = UUID.randomUUID();
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private UserReadModelRepository userReadModelRepository;
    @Mock
    private BlockReadModelRepository blockReadModelRepository;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    private CreateNotificationUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new CreateNotificationUseCase(
                notificationRepository, userReadModelRepository, blockReadModelRepository, applicationEventPublisher);
    }

    @Test
    void shouldInsertTheNotificationAndPublishItsCreationWhenInserted() {
        when(userReadModelRepository.findAccountStatus(RECIPIENT_ID))
                .thenReturn(Optional.of(UserAccountStatus.ACCEPTED));
        when(notificationRepository.insertIfAbsent(any())).thenReturn(true);

        var created = useCase.create(command(ACTOR_ID, RECIPIENT_ID));

        assertThat(created).isTrue();
        var inserted = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).insertIfAbsent(inserted.capture());
        assertThat(inserted.getValue().type()).isEqualTo(NotificationType.POST_LIKE);
        assertThat(inserted.getValue().recipientId().value()).isEqualTo(RECIPIENT_ID);
        assertThat(inserted.getValue().actorId().value()).isEqualTo(ACTOR_ID);
        assertThat(inserted.getValue().sourceEventId().value()).isEqualTo(EVENT_ID);
        assertThat(inserted.getValue().target()).isEqualTo(NotificationTarget.post(POST_ID));
        assertThat(inserted.getValue().createdAt()).isEqualTo(OCCURRED_AT);
        verify(applicationEventPublisher).publishEvent(
                new NotificationCreatedDomainEvent(inserted.getValue().id().value()));
    }

    @Test
    void shouldNotPublishAnythingWhenTheInsertWasADuplicate() {
        when(notificationRepository.insertIfAbsent(any())).thenReturn(false);

        var created = useCase.create(command(ACTOR_ID, RECIPIENT_ID));

        assertThat(created).isFalse();
        verifyNoInteractions(applicationEventPublisher);
    }

    @Test
    void shouldCreateTheNotificationWhenTheRecipientIsNotInTheUsersReadModelYet() {
        when(userReadModelRepository.findAccountStatus(RECIPIENT_ID)).thenReturn(Optional.empty());
        when(notificationRepository.insertIfAbsent(any())).thenReturn(true);

        assertThat(useCase.create(command(ACTOR_ID, RECIPIENT_ID))).isTrue();
    }

    @Test
    void shouldNotNotifyTheActorAboutTheirOwnAction() {
        var created = useCase.create(command(ACTOR_ID, ACTOR_ID));

        assertThat(created).isFalse();
        verifyNoInteractions(notificationRepository, applicationEventPublisher);
    }

    @Test
    void shouldNotNotifyADeletedRecipient() {
        when(userReadModelRepository.findAccountStatus(RECIPIENT_ID))
                .thenReturn(Optional.of(UserAccountStatus.DELETED));

        assertThat(useCase.create(command(ACTOR_ID, RECIPIENT_ID))).isFalse();
        verifyNoInteractions(notificationRepository, applicationEventPublisher);
    }

    @Test
    void shouldNotNotifyABannedOrUnknownStatusRecipient() {
        when(userReadModelRepository.findAccountStatus(RECIPIENT_ID))
                .thenReturn(Optional.of(UserAccountStatus.BANNED), Optional.of(UserAccountStatus.UNKNOWN));

        assertThat(useCase.create(command(ACTOR_ID, RECIPIENT_ID))).isFalse();
        assertThat(useCase.create(command(ACTOR_ID, RECIPIENT_ID))).isFalse();
        verify(notificationRepository, never()).insertIfAbsent(any());
    }

    @Test
    void shouldNotNotifyAcrossABlockInEitherDirection() {
        when(blockReadModelRepository.existsBetween(ACTOR_ID, RECIPIENT_ID)).thenReturn(true);

        assertThat(useCase.create(command(ACTOR_ID, RECIPIENT_ID))).isFalse();
        verifyNoInteractions(notificationRepository, applicationEventPublisher);
    }

    private static CreateNotificationCommand command(UUID actorId, UUID recipientId) {
        return new CreateNotificationCommand(EVENT_ID, CORRELATION_ID, OCCURRED_AT, NotificationType.POST_LIKE,
                recipientId, actorId, NotificationTarget.post(POST_ID));
    }
}
