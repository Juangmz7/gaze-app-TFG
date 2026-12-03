package com.app.notificationservice.notification.application.usecase;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.notification.application.commands.MarkNotificationsReadCommand;
import com.app.notificationservice.notification.application.repository.NotificationGroupRepository;
import com.app.notificationservice.notification.application.repository.NotificationInboxRepository;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationIds;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MarkNotificationsReadUseCaseTest {

    private final RecipientId recipient = new RecipientId(UUID.randomUUID());
    private final NotificationIds ids = NotificationIds.parse(List.of(UUID.randomUUID().toString()));

    @Mock
    private NotificationGroupRepository notificationGroupRepository;
    @Mock
    private NotificationInboxRepository notificationInboxRepository;

    @InjectMocks
    private MarkNotificationsReadUseCase useCase;

    @BeforeEach
    void setUp() {
        when(notificationGroupRepository.markRead(eq(recipient), eq(ids), any(), any())).thenReturn(1);
        when(notificationInboxRepository.countUnread(recipient)).thenReturn(3L);
    }

    @Test
    void shouldMarkTheItemsThenReturnTheUnreadCountOfTheSameRecipient() {
        var unreadCount = useCase.markRead(new MarkNotificationsReadCommand(recipient, ids, null));

        assertThat(unreadCount).isEqualTo(3L);
        InOrder order = inOrder(notificationGroupRepository, notificationInboxRepository);
        order.verify(notificationGroupRepository).markRead(eq(recipient), eq(ids), any(), any());
        order.verify(notificationInboxRepository).countUnread(recipient);
    }

    @Test
    void shouldMarkUpToNowWhenTheClientSentNoUpTo() {
        var before = Instant.now().truncatedTo(ChronoUnit.MICROS);

        useCase.markRead(new MarkNotificationsReadCommand(recipient, ids, null));

        var upTo = captureUpTo();
        assertThat(upTo.instant()).isEqualTo(upTo.readAt());
        assertThat(upTo.readAt()).isBetween(before, Instant.now());
    }

    @Test
    void shouldMarkUpToTheMomentTheClientLoadedTheItemsTruncatedToMicroseconds() {
        var loadedAt = Instant.parse("2026-12-01T12:00:00.123456789Z");

        useCase.markRead(new MarkNotificationsReadCommand(recipient, ids, loadedAt));

        assertThat(captureUpTo().instant()).isEqualTo(Instant.parse("2026-12-01T12:00:00.123456Z"));
    }

    @Test
    void shouldNeverMarkUpToAMomentAfterNow() {
        useCase.markRead(new MarkNotificationsReadCommand(recipient, ids, Instant.now().plus(1, ChronoUnit.DAYS)));

        var upTo = captureUpTo();
        assertThat(upTo.instant()).isEqualTo(upTo.readAt());
    }

    @Test
    void shouldKeepAnAncientUpToInsideTheDatabaseRange() {
        useCase.markRead(new MarkNotificationsReadCommand(recipient, ids, Instant.MIN));

        assertThat(captureUpTo().instant()).isEqualTo(MarkNotificationsReadUseCase.MIN_UP_TO);
    }

    private UpTo captureUpTo() {
        var upTo = ArgumentCaptor.forClass(Instant.class);
        var readAt = ArgumentCaptor.forClass(Instant.class);
        verify(notificationGroupRepository).markRead(eq(recipient), eq(ids), upTo.capture(), readAt.capture());
        return new UpTo(upTo.getValue(), readAt.getValue());
    }

    private record UpTo(Instant instant, Instant readAt) {
    }
}
