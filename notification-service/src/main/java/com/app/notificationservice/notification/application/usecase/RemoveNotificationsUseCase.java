package com.app.notificationservice.notification.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.notification.application.commands.RemoveNotificationsCommand;
import com.app.notificationservice.notification.application.repository.NotificationRepository;

@Slf4j
@Service
@RequiredArgsConstructor
public class RemoveNotificationsUseCase {

    private final NotificationRepository notificationRepository;

    @Transactional
    public int remove(RemoveNotificationsCommand command) {
        var removed = notificationRepository.remove(command.removal());
        log.info("Removed {} notifications matching {}, event: {}, correlationId: {}",
                removed, command.removal(), command.eventId(), command.correlationId());
        return removed;
    }
}
