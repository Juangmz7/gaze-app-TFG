package com.app.notificationservice.notification.infrastructure.dto;

import java.time.Instant;
import java.util.List;

/**
 * The ids are taken as text and have no Bean Validation: {@code NotificationIds} checks them and answers
 * 400 invalid_notification_ids. {@code upTo} (optional) must be an ISO-8601 instant, else 400 VALIDATION_ERROR.
 */
public record MarkNotificationsReadRequest(List<String> ids, Instant upTo) {
}
