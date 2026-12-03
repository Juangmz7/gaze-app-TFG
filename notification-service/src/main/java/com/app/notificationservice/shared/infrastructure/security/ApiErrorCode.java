package com.app.notificationservice.shared.infrastructure.security;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum ApiErrorCode {
    NOT_FOUND,
    FORBIDDEN,
    BAD_REQUEST,
    INVALID_JWT,
    CONFLICT,
    VALIDATION_ERROR,
    INTERNAL_ERROR,
    // Feature-specific codes are snake_case on the wire (@JsonProperty), as the API contract spells them.
    @JsonProperty("invalid_device_token")
    INVALID_DEVICE_TOKEN,
    @JsonProperty("invalid_cursor")
    INVALID_CURSOR,
    @JsonProperty("invalid_limit")
    INVALID_LIMIT,
    @JsonProperty("invalid_filter")
    INVALID_FILTER,
    @JsonProperty("notification_not_found")
    NOTIFICATION_NOT_FOUND,
    @JsonProperty("invalid_notification_ids")
    INVALID_NOTIFICATION_IDS
}
