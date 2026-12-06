package com.app.notificationservice.push.infrastructure.fcm;

import java.time.Duration;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Firebase Cloud Messaging, used only when {@code notifications.push.enabled=true}. The credentials are a
 * service-account JSON file mounted from a secret (never committed, never in an environment variable
 * value); with push disabled they may stay blank and nothing reads them.
 */
@Data
@Validated
@ConfigurationProperties(prefix = "notifications.push.fcm")
public class FcmProperties {

    private static final Duration MAX_TIMEOUT = Duration.ofMillis(Integer.MAX_VALUE);

    /** Path of the service-account JSON file (env FCM_CREDENTIALS_PATH). */
    private String credentialsPath = "";

    /** Firebase / Google Cloud project id the messages are sent through (env FCM_PROJECT_ID). */
    private String projectId = "";

    /** Longest wait to open the connection to FCM. */
    @NotNull
    private Duration connectTimeout = Duration.ofSeconds(5);

    /** Longest wait for FCM's answer (also used as the request write timeout). */
    @NotNull
    private Duration readTimeout = Duration.ofSeconds(10);

    @AssertTrue(message = "notifications.push.fcm.connect-timeout must be positive and at most Integer.MAX_VALUE ms")
    public boolean isConnectTimeoutValid() {
        return isValidTimeout(connectTimeout);
    }

    @AssertTrue(message = "notifications.push.fcm.read-timeout must be positive and at most Integer.MAX_VALUE ms")
    public boolean isReadTimeoutValid() {
        return isValidTimeout(readTimeout);
    }

    private static boolean isValidTimeout(Duration timeout) {
        return timeout != null && timeout.isPositive() && timeout.compareTo(MAX_TIMEOUT) <= 0;
    }
}
