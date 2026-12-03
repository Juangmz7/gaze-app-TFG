package com.app.notificationservice.notification.domain.model.valueobj;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.app.notificationservice.notification.domain.exception.InvalidNotificationIdsException;

/**
 * The inbox items (notification groups) one request acts on: 1..{@value #MAX_SIZE} ids, duplicates collapsed
 * in their first order. The limit counts the entries the client sent, before collapsing, so a request is
 * bounded whatever it repeats.
 */
public record NotificationIds(Set<NotificationGroupId> values) {

    public static final int MAX_SIZE = 100;

    // UUID.fromString also accepts non-canonical forms such as "1-1-1-1-1"
    private static final Pattern CANONICAL_UUID = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    public NotificationIds {
        if (values == null || values.isEmpty() || values.size() > MAX_SIZE) {
            throw invalidSize();
        }
        if (values.stream().anyMatch(Objects::isNull)) {
            throw invalidFormat();
        }
        values = Collections.unmodifiableSet(new LinkedHashSet<>(values));
    }

    public static NotificationIds parse(List<String> rawIds) {
        if (rawIds == null || rawIds.isEmpty() || rawIds.size() > MAX_SIZE) {
            throw invalidSize();
        }
        var ids = new LinkedHashSet<NotificationGroupId>();
        for (var rawId : rawIds) {
            if (rawId == null || !CANONICAL_UUID.matcher(rawId).matches()) {
                throw invalidFormat();
            }
            ids.add(new NotificationGroupId(UUID.fromString(rawId)));
        }
        return new NotificationIds(ids);
    }

    private static InvalidNotificationIdsException invalidSize() {
        return new InvalidNotificationIdsException(
                String.format("ids must hold from 1 to %d notification ids", MAX_SIZE));
    }

    private static InvalidNotificationIdsException invalidFormat() {
        return new InvalidNotificationIdsException("ids must be canonical UUIDs (8-4-4-4-12 hexadecimal digits)");
    }
}
