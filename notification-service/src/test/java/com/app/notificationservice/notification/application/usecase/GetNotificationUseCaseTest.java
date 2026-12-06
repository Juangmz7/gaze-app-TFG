package com.app.notificationservice.notification.application.usecase;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.notification.application.commands.GetNotificationQuery;
import com.app.notificationservice.notification.application.repository.NotificationInboxRepository;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.NotificationNotFoundException;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.notification.testutil.NotificationViewMother;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetNotificationUseCaseTest {

    private static final RecipientId RECIPIENT = new RecipientId(UUID.randomUUID());

    @Mock
    private NotificationInboxRepository notificationInboxRepository;

    @InjectMocks
    private GetNotificationUseCase useCase;

    @Test
    void shouldReturnTheCallersItem() {
        var view = NotificationViewMother.unread(NotificationType.COMMENT_LIKE);
        var id = new NotificationGroupId(view.id());
        when(notificationInboxRepository.findItem(RECIPIENT, id)).thenReturn(Optional.of(view));

        var found = useCase.get(new GetNotificationQuery(RECIPIENT, id));

        assertThat(found).isEqualTo(view);
    }

    @Test
    void shouldAnswerNotFoundForAnUnknownOrAnotherUsersItem() {
        var id = new NotificationGroupId(UUID.randomUUID());
        when(notificationInboxRepository.findItem(RECIPIENT, id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.get(new GetNotificationQuery(RECIPIENT, id)))
                .isInstanceOf(NotificationNotFoundException.class)
                .hasMessageContaining(id.value().toString());
    }
}
