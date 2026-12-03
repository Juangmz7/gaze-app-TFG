package com.app.notificationservice.notification.application.usecase;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.notification.application.repository.NotificationInboxRepository;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CountUnreadNotificationsUseCaseTest {

    @Mock
    private NotificationInboxRepository notificationInboxRepository;

    @InjectMocks
    private CountUnreadNotificationsUseCase useCase;

    @Test
    void shouldReturnTheUnreadItemsOfTheRecipient() {
        var recipient = new RecipientId(UUID.randomUUID());
        when(notificationInboxRepository.countUnread(recipient)).thenReturn(4L);

        assertThat(useCase.count(recipient)).isEqualTo(4L);
    }
}
