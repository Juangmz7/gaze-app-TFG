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
    INVALID_DEVICE_TOKEN
}
