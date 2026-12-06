package com.app.notificationservice.notification.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.notification.application.commands.ListNotificationsQuery;
import com.app.notificationservice.notification.application.dto.NotificationPage;
import com.app.notificationservice.notification.application.dto.NotificationView;
import com.app.notificationservice.notification.application.repository.NotificationInboxRepository;
import com.app.notificationservice.shared.application.pagination.KeysetPage;

/**
 * One keyset page of the caller's inbox, newest activity first, read and unread items together, plus the
 * unread count. An item can move to the top while the client pages (new activity bumps last_activity_at):
 * the client deduplicates by id and picks the moved item up on refresh.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ListNotificationsUseCase {

    private final NotificationInboxRepository notificationInboxRepository;

    @Transactional(readOnly = true)
    public NotificationPage list(ListNotificationsQuery query) {
        var page = findPage(query);
        var unreadCount = notificationInboxRepository.countUnread(query.recipientId());

        log.info("Inbox page of recipient {} (filter {}, after {}): items={}, hasNext={}, unread={}",
                query.recipientId().value(), query.filter(), query.after(), page.items().size(), page.hasNext(),
                unreadCount);
        return new NotificationPage(page.items(), page.nextPosition(), unreadCount);
    }

    private KeysetPage<NotificationView> findPage(ListNotificationsQuery query) {
        var rows = notificationInboxRepository.findPage(
                query.recipientId(), query.filter(), query.after(), query.limit().lookaheadSize());
        return KeysetPage.fromLookahead(rows, query.limit(), NotificationView::position);
    }
}
