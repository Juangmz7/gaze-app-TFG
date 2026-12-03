package com.app.notificationservice.shared.domain.model.user.valueobj;

import com.app.notificationservice.shared.domain.exception.InvalidUserIdException;

import java.util.UUID;

public record UserId(UUID value) {

    public UserId {
        if (value == null) {
            throw new InvalidUserIdException("User ID must not be null");
        }
    }
}
