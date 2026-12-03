package com.app.notificationservice.notification.application.usecase;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.notification.application.commands.MarkNotificationsReadCommand;
import com.app.notificationservice.notification.application.repository.NotificationGroupRepository;
import com.app.notificationservice.notification.application.repository.NotificationInboxRepository;

/**
 * Marks the caller's selected inbox items as read and returns the new unread count (the badge). An item
 * whose last activity is after {@code upTo} got activity the user has not seen, so it stays unread. The
 * read time comes from the service clock, the one the push scheduling uses: a pending push of an item read
 * after it was scheduled is skipped.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MarkNotificationsReadUseCase {

    // Older than any item, and inside PostgreSQL's timestamptz range (KeysetCursorCodec uses the same bound)
    static final Instant MIN_UP_TO = Instant.parse("0001-01-01T00:00:00Z");

    private final NotificationGroupRepository notificationGroupRepository;
    private final NotificationInboxRepository notificationInboxRepository;
    private final Clock clock;

    @Transactional
    public long markRead(MarkNotificationsReadCommand command) {
        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var upTo = effectiveUpTo(command.upTo(), now);

        var marked = notificationGroupRepository.markRead(command.recipientId(), command.ids(), upTo, now);
        var unreadCount = notificationInboxRepository.countUnread(command.recipientId());

        log.info("Marked {} of {} requested inbox items read for recipient {} (up to {}), unread: {}",
                marked, command.ids().values().size(), command.recipientId().value(), upTo, unreadCount);
        return unreadCount;
    }

    /**
     * Default now. A client clock ahead of the server cannot reach activity that has not happened yet, and
     * an instant older than any item marks nothing either way: both are clamped, which also keeps the value
     * inside PostgreSQL's timestamp range.
     */
    private static Instant effectiveUpTo(Instant requested, Instant now) {
        if (requested == null || requested.isAfter(now)) {
            return now;
        }
        if (requested.isBefore(MIN_UP_TO)) {
            return MIN_UP_TO;
        }
        return requested.truncatedTo(ChronoUnit.MICROS);
    }
}
