package com.app.notificationservice.notification.domain.enums;

import java.util.EnumMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationTypeTest {

    @Test
    void shouldMapEveryTypeToTheFilterCategoryOfTheApp() {
        var expected = new EnumMap<NotificationType, NotificationCategory>(Map.of(
                NotificationType.POST_LIKE, NotificationCategory.LIKES,
                NotificationType.COMMENT_LIKE, NotificationCategory.LIKES,
                NotificationType.POST_COMMENT, NotificationCategory.COMMENTS,
                NotificationType.COMMENT_REPLY, NotificationCategory.COMMENTS,
                NotificationType.COLLAB_REQUEST, NotificationCategory.COLLABORATIONS,
                NotificationType.COLLAB_REQUEST_ACCEPTED, NotificationCategory.COLLABORATIONS,
                NotificationType.COLLAB_REQUEST_DECLINED, NotificationCategory.COLLABORATIONS,
                NotificationType.FOLLOW, NotificationCategory.OTHER,
                NotificationType.POST_SHARE, NotificationCategory.OTHER
        ));

        assertThat(expected).hasSize(NotificationType.values().length);
        for (var type : NotificationType.values()) {
            assertThat(type.category()).as(type.name()).isEqualTo(expected.get(type));
        }
    }
}
