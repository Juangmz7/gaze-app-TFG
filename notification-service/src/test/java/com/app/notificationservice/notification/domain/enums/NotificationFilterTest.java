package com.app.notificationservice.notification.domain.enums;

import java.util.Arrays;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.app.notificationservice.notification.domain.exception.InvalidNotificationFilterException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationFilterTest {

    @Test
    void shouldListEverythingWhenTheClientSendsNoFilter() {
        assertThat(NotificationFilter.parseOptional(null)).isEqualTo(NotificationFilter.ALL);
    }

    @Test
    void shouldParseTheLowercaseFiltersOfTheApp() {
        assertThat(NotificationFilter.parseOptional("all")).isEqualTo(NotificationFilter.ALL);
        assertThat(NotificationFilter.parseOptional("likes")).isEqualTo(NotificationFilter.LIKES);
        assertThat(NotificationFilter.parseOptional("comments")).isEqualTo(NotificationFilter.COMMENTS);
        assertThat(NotificationFilter.parseOptional("collaborations")).isEqualTo(NotificationFilter.COLLABORATIONS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "LIKES", "Likes", "other", "follows", "like", " likes", "all,likes"})
    void shouldRejectAnythingElseAsInvalidFilter(String raw) {
        assertThatThrownBy(() -> NotificationFilter.parseOptional(raw))
                .isInstanceOf(InvalidNotificationFilterException.class);
    }

    @Test
    void shouldMapEachFilterToTheCategoryItListsAndAllToNone() {
        assertThat(NotificationFilter.ALL.category()).isEmpty();
        assertThat(NotificationFilter.LIKES.category()).contains(NotificationCategory.LIKES);
        assertThat(NotificationFilter.COMMENTS.category()).contains(NotificationCategory.COMMENTS);
        assertThat(NotificationFilter.COLLABORATIONS.category()).contains(NotificationCategory.COLLABORATIONS);
    }

    @Test
    void shouldListOtherItemsOnlyWithAll() {
        var categories = Arrays.stream(NotificationFilter.values())
                .map(NotificationFilter::category)
                .flatMap(Optional::stream)
                .toList();

        assertThat(categories).doesNotContain(NotificationCategory.OTHER);
        assertThat(Arrays.stream(NotificationType.values())
                .filter(type -> type.category() == NotificationCategory.OTHER))
                .containsExactlyInAnyOrder(NotificationType.FOLLOW, NotificationType.POST_SHARE);
    }
}
