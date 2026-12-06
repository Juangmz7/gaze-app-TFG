package com.app.notificationservice.notification.application.usecase;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.notification.application.commands.ListNotificationsQuery;
import com.app.notificationservice.notification.application.dto.NotificationView;
import com.app.notificationservice.notification.application.repository.NotificationInboxRepository;
import com.app.notificationservice.notification.domain.enums.NotificationFilter;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.notification.testutil.NotificationViewMother;
import com.app.notificationservice.shared.domain.model.pagination.KeysetPosition;
import com.app.notificationservice.shared.domain.model.pagination.PageLimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ListNotificationsUseCaseTest {

    private static final RecipientId RECIPIENT = new RecipientId(UUID.randomUUID());

    @Mock
    private NotificationInboxRepository notificationInboxRepository;

    @InjectMocks
    private ListNotificationsUseCase useCase;

    @Test
    void shouldReadOneRowMoreThanTheLimitAndPointTheNextPageAtTheLastItem() {
        var rows = views(4);
        var query = new ListNotificationsQuery(RECIPIENT, NotificationFilter.ALL, null, new PageLimit(3));
        when(notificationInboxRepository.findPage(RECIPIENT, NotificationFilter.ALL, null, 4)).thenReturn(rows);
        when(notificationInboxRepository.countUnread(RECIPIENT)).thenReturn(7L);

        var page = useCase.list(query);

        assertThat(page.items()).containsExactlyElementsOf(rows.subList(0, 3));
        assertThat(page.nextPosition()).isEqualTo(new KeysetPosition(rows.get(2).lastActivityAt(), rows.get(2).id()));
        assertThat(page.unreadCount()).isEqualTo(7L);
    }

    @Test
    void shouldEndTheListWhenNoLookaheadRowCameBack() {
        var rows = views(2);
        var after = new KeysetPosition(Instant.parse("2026-12-01T00:00:00Z"), UUID.randomUUID());
        var query = new ListNotificationsQuery(RECIPIENT, NotificationFilter.LIKES, after, new PageLimit(3));
        when(notificationInboxRepository.findPage(RECIPIENT, NotificationFilter.LIKES, after, 4)).thenReturn(rows);
        when(notificationInboxRepository.countUnread(RECIPIENT)).thenReturn(0L);

        var page = useCase.list(query);

        assertThat(page.items()).containsExactlyElementsOf(rows);
        assertThat(page.nextPosition()).isNull();
        verify(notificationInboxRepository).findPage(RECIPIENT, NotificationFilter.LIKES, after, 4);
    }

    @Test
    void shouldCountUnreadItemsOfEveryCategoryWhateverTheFilter() {
        var query = new ListNotificationsQuery(RECIPIENT, NotificationFilter.COLLABORATIONS, null, new PageLimit(20));
        when(notificationInboxRepository.findPage(RECIPIENT, NotificationFilter.COLLABORATIONS, null, 21))
                .thenReturn(List.of());
        when(notificationInboxRepository.countUnread(RECIPIENT)).thenReturn(5L);

        var page = useCase.list(query);

        assertThat(page.items()).isEmpty();
        assertThat(page.unreadCount()).isEqualTo(5L);
    }

    @Test
    void shouldRejectAQueryWithoutRecipientFilterOrLimit() {
        var limit = new PageLimit(20);

        assertThatThrownBy(() -> new ListNotificationsQuery(null, NotificationFilter.ALL, null, limit))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ListNotificationsQuery(RECIPIENT, null, null, limit))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ListNotificationsQuery(RECIPIENT, NotificationFilter.ALL, null, null))
                .isInstanceOf(NullPointerException.class);
    }

    private static List<NotificationView> views(int count) {
        return IntStream.range(0, count)
                .mapToObj(index -> NotificationViewMother.unread(NotificationType.POST_LIKE))
                .toList();
    }
}
