package com.app.notificationservice.notification.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.notification.application.repository.NotificationInboxRepository;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;

/** Unread inbox items of the caller (the tab badge), the same count the list returns. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CountUnreadNotificationsUseCase {

    private final NotificationInboxRepository notificationInboxRepository;

    @Transactional(readOnly = true)
    public long count(RecipientId recipientId) {
        var unreadCount = notificationInboxRepository.countUnread(recipientId);
        log.debug("Unread inbox items of recipient {}: {}", recipientId.value(), unreadCount);
        return unreadCount;
    }
}
