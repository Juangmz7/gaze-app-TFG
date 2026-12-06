package com.app.notificationservice.user.domain.model;

/**
 * Account status of a user as social-service publishes it. The read model keeps the producer's
 * value as text, so a status this service does not know yet maps to {@link #UNKNOWN} instead of
 * failing.
 */
public enum UserAccountStatus {
    ACCEPTED,
    BANNED,
    DELETED,
    UNKNOWN;

    public static UserAccountStatus fromValue(String value) {
        if (value == null) {
            return UNKNOWN;
        }
        for (var status : values()) {
            if (status != UNKNOWN && status.name().equals(value)) {
                return status;
            }
        }
        return UNKNOWN;
    }

    public boolean canBeNotified() {
        return this == ACCEPTED;
    }
}
