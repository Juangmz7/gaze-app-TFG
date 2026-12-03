package com.app.notificationservice.notification.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.notification.application.commands.GetNotificationQuery;
import com.app.notificationservice.notification.application.dto.NotificationView;
import com.app.notificationservice.notification.application.repository.NotificationInboxRepository;
import com.app.notificationservice.notification.domain.exception.NotificationNotFoundException;

/**
 * One inbox item of the caller, in the list's shape: the app upserts it when a push arrives while it is
 * open. Unknown ids and other users' items are both "not found".
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GetNotificationUseCase {

    private final NotificationInboxRepository notificationInboxRepository;

    @Transactional(readOnly = true)
    public NotificationView get(GetNotificationQuery query) {
        return notificationInboxRepository.findItem(query.recipientId(), query.notificationId())
                .orElseThrow(() -> notFound(query));
    }

    private static NotificationNotFoundException notFound(GetNotificationQuery query) {
        log.info("Inbox item {} not found for recipient {}", query.notificationId().value(),
                query.recipientId().value());
        return new NotificationNotFoundException(query.notificationId().value());
    }
}
