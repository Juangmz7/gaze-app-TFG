package com.app.notificationservice.notification.testutil;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;

import com.app.notificationservice.notification.application.repository.NotificationGroupRepository;
import com.app.notificationservice.notification.application.repository.NotificationRepository;
import com.app.notificationservice.notification.application.usecase.CreateNotificationUseCase;
import com.app.notificationservice.notification.domain.model.Notification;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;
import com.app.notificationservice.user.application.repository.BlockReadModelRepository;
import com.app.notificationservice.user.application.repository.UserReadModelRepository;
import com.app.notificationservice.user.domain.model.UserAccountStatus;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

/**
 * A real {@link CreateNotificationUseCase} over mocked ports, so the per-type use case tests exercise
 * the shared rules (self, block, recipient status, duplicates) together with their recipient resolution.
 */
public final class NotificationUseCaseTestSupport {

    public final NotificationRepository notificationRepository = mock(NotificationRepository.class);
    public final NotificationGroupRepository notificationGroupRepository = mock(NotificationGroupRepository.class);
    public final UserReadModelRepository userReadModelRepository = mock(UserReadModelRepository.class);
    public final BlockReadModelRepository blockReadModelRepository = mock(BlockReadModelRepository.class);
    public final ApplicationEventPublisher applicationEventPublisher = mock(ApplicationEventPublisher.class);
    public final CreateNotificationUseCase createNotificationUseCase = new CreateNotificationUseCase(
            notificationRepository, notificationGroupRepository, userReadModelRepository, blockReadModelRepository,
            applicationEventPublisher);

    public NotificationUseCaseTestSupport() {
        lenient().when(notificationRepository.insertIfAbsent(any())).thenReturn(true);
        lenient().when(notificationGroupRepository.upsertFor(any()))
                .thenAnswer(invocation -> new NotificationGroupId(UUID.randomUUID()));
    }

    public void givenBlocked(UUID userId, UUID otherUserId) {
        when(blockReadModelRepository.existsBetween(
                Objects.requireNonNull(userId), Objects.requireNonNull(otherUserId))).thenReturn(true);
    }

    public void givenStatus(UUID userId, UserAccountStatus status) {
        when(userReadModelRepository.findAccountStatus(Objects.requireNonNull(userId)))
                .thenReturn(Optional.of(Objects.requireNonNull(status)));
    }

    /** Every notification handed to the repository, in order (empty when none was). */
    public List<Notification> insertedNotifications() {
        return mockingDetails(notificationRepository).getInvocations().stream()
                .filter(invocation -> invocation.getMethod().getName().equals("insertIfAbsent"))
                .map(invocation -> (Notification) invocation.getArgument(0))
                .toList();
    }
}
