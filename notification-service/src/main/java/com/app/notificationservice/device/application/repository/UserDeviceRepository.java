package com.app.notificationservice.device.application.repository;

import java.util.UUID;

import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;

public interface UserDeviceRepository {

    /**
     * Registers the token for the user, or takes over an existing row with the same token (it moves to
     * the last user that registers it and becomes active again). Returns the device id.
     */
    UUID register(UUID userId, DeviceToken token, DevicePlatform platform);

    /** Deletes the user's device with this token; false when the user has none (idempotent). */
    boolean unregister(UUID userId, DeviceToken token);

    /** Deactivates an active device (the provider rejected its token); false when it was not active. */
    boolean deactivate(UUID deviceId);
}
