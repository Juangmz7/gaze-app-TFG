package com.app.notificationservice.notification.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.notification.application.commands.RemoveNotificationsCommand;
import com.app.notificationservice.notification.application.repository.NotificationGroupRepository;
import com.app.notificationservice.notification.application.repository.NotificationRepository;

/**
 * Removes the notifications an event invalidates and, in the same transaction, recomputes the inbox
 * groups they belonged to (deleting the ones left empty). The groups keep their read state.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RemoveNotificationsUseCase {

    private final NotificationRepository notificationRepository;
    private final NotificationGroupRepository notificationGroupRepository;

    @Transactional
    public int remove(RemoveNotificationsCommand command) {
        var removed = notificationRepository.remove(command.removal());
        var deletedGroups = removed.groupIds().isEmpty()
                ? 0
                : notificationGroupRepository.recomputeAfterRemoval(removed.groupIds());
        log.info("Removed {} notifications matching {} ({} groups recomputed, {} deleted as empty), event: {}, "
                        + "correlationId: {}",
                removed.count(), command.removal(), removed.groupIds().size(), deletedGroups, command.eventId(),
                command.correlationId());
        return removed.count();
    }
}
