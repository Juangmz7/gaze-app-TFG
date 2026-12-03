package com.app.notificationservice.notification.application.usecase;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.notification.application.commands.RemoveNotificationsCommand;
import com.app.notificationservice.notification.application.dto.RemovedNotifications;
import com.app.notificationservice.notification.application.repository.NotificationGroupRepository;
import com.app.notificationservice.notification.application.repository.NotificationRepository;
import com.app.notificationservice.notification.domain.model.NotificationRemoval;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RemoveNotificationsUseCaseTest {

    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private NotificationGroupRepository notificationGroupRepository;

    @InjectMocks
    private RemoveNotificationsUseCase useCase;

    @Test
    void shouldDeleteEveryMatchingNotificationThenRecomputeTheirGroupsKeepingTheReadState() {
        var removal = NotificationRemoval.postLike(UUID.randomUUID(), UUID.randomUUID());
        var groupIds = Set.of(new NotificationGroupId(UUID.randomUUID()), new NotificationGroupId(UUID.randomUUID()));
        when(notificationRepository.remove(removal)).thenReturn(new RemovedNotifications(3, groupIds));
        when(notificationGroupRepository.recomputeAfterRemoval(groupIds)).thenReturn(1);

        var removed = useCase.remove(command(removal));

        assertThat(removed).isEqualTo(3);
        InOrder order = inOrder(notificationRepository, notificationGroupRepository);
        order.verify(notificationRepository).remove(removal);
        order.verify(notificationGroupRepository).recomputeAfterRemoval(groupIds);
        verify(notificationGroupRepository, never()).recomputeAfterNewActivity(any());
    }

    @Test
    void shouldTreatNothingToRemoveAsSuccessWithoutTouchingAnyGroup() {
        var removal = NotificationRemoval.user(UUID.randomUUID());
        when(notificationRepository.remove(removal)).thenReturn(RemovedNotifications.none());

        var removed = useCase.remove(command(removal));

        assertThat(removed).isZero();
        verifyNoInteractions(notificationGroupRepository);
    }

    private static RemoveNotificationsCommand command(NotificationRemoval removal) {
        return new RemoveNotificationsCommand(UUID.randomUUID(), UUID.randomUUID(), removal);
    }
}
