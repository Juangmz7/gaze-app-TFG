package com.app.notificationservice.notification.application.usecase;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.notification.application.commands.RemoveNotificationsCommand;
import com.app.notificationservice.notification.application.repository.NotificationRepository;
import com.app.notificationservice.notification.domain.model.NotificationRemoval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RemoveNotificationsUseCaseTest {

    @Mock
    private NotificationRepository notificationRepository;

    @InjectMocks
    private RemoveNotificationsUseCase useCase;

    @Test
    void shouldDeleteEveryMatchingNotificationAndReportHowMany() {
        var removal = NotificationRemoval.postLike(UUID.randomUUID(), UUID.randomUUID());
        when(notificationRepository.remove(removal)).thenReturn(2);

        var removed = useCase.remove(new RemoveNotificationsCommand(UUID.randomUUID(), UUID.randomUUID(), removal));

        assertThat(removed).isEqualTo(2);
    }

    @Test
    void shouldTreatNothingToRemoveAsSuccess() {
        var removal = NotificationRemoval.user(UUID.randomUUID());
        when(notificationRepository.remove(removal)).thenReturn(0);

        var removed = useCase.remove(new RemoveNotificationsCommand(UUID.randomUUID(), UUID.randomUUID(), removal));

        assertThat(removed).isZero();
    }
}
