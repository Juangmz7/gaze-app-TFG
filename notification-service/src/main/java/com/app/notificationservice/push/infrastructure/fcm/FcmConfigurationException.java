package com.app.notificationservice.push.infrastructure.fcm;

/** Push is enabled but the FCM configuration cannot be used: the application must not start. */
public class FcmConfigurationException extends IllegalStateException {

    public FcmConfigurationException(String message) {
        super(message);
    }

    public FcmConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}
