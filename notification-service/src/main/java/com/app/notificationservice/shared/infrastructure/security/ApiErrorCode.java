package com.app.notificationservice.shared.infrastructure.security;

public enum ApiErrorCode {
    NOT_FOUND,
    FORBIDDEN,
    BAD_REQUEST,
    INVALID_JWT,
    CONFLICT,
    VALIDATION_ERROR,
    INTERNAL_ERROR
    // Feature-specific codes are snake_case on the wire (@JsonProperty), as the API contract spells them.
}
