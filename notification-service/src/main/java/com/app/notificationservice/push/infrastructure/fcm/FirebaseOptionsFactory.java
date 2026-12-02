package com.app.notificationservice.push.infrastructure.fcm;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import com.google.firebase.FirebaseOptions;

/**
 * Builds the {@link FirebaseOptions} of the push FirebaseApp from {@code notifications.push.fcm.*}. Every
 * problem is a {@link FcmConfigurationException} naming the property, so an enabled service with missing or
 * unreadable credentials stops at startup instead of failing each delivery. Messages never quote the file.
 */
final class FirebaseOptionsFactory {

    private static final String CREDENTIALS_PROPERTY = "notifications.push.fcm.credentials-path (FCM_CREDENTIALS_PATH)";
    private static final String PROJECT_ID_PROPERTY = "notifications.push.fcm.project-id (FCM_PROJECT_ID)";

    private FirebaseOptionsFactory() {
    }

    static FirebaseOptions fromProperties(FcmProperties properties) {
        requireText(properties.getProjectId(), PROJECT_ID_PROPERTY);
        var credentials = loadCredentials(properties.getCredentialsPath());
        requireMatchingProject(properties.getProjectId(), credentials);
        return options(properties, credentials).build();
    }

    /**
     * A service-account key belongs to one project: a different (or placeholder) project id would make every send
     * fail with a retried auth error instead of stopping the startup. Keys without a project id are not checked.
     */
    static void requireMatchingProject(String projectId, GoogleCredentials credentials) {
        if (credentials instanceof ServiceAccountCredentials serviceAccount && serviceAccount.getProjectId() != null
                && !serviceAccount.getProjectId().equals(projectId)) {
            throw new FcmConfigurationException(String.format(
                    "%s is '%s' but the FCM service-account key belongs to project '%s'",
                    PROJECT_ID_PROPERTY, projectId, serviceAccount.getProjectId()));
        }
    }

    static FirebaseOptions.Builder options(FcmProperties properties, GoogleCredentials credentials) {
        var readTimeout = toMillis(properties.getReadTimeout());
        return FirebaseOptions.builder()
                .setCredentials(credentials)
                .setProjectId(properties.getProjectId())
                .setConnectTimeout(toMillis(properties.getConnectTimeout()))
                .setReadTimeout(readTimeout)
                .setWriteTimeout(readTimeout);
    }

    static GoogleCredentials loadCredentials(String credentialsPath) {
        requireText(credentialsPath, CREDENTIALS_PROPERTY);
        var file = toPath(credentialsPath);
        if (!Files.isRegularFile(file) || !Files.isReadable(file)) {
            throw new FcmConfigurationException(String.format(
                    "notifications.push.enabled=true but the FCM credentials file %s (%s) does not exist or is not "
                            + "readable", file, CREDENTIALS_PROPERTY));
        }
        try (var stream = Files.newInputStream(file)) {
            return ServiceAccountCredentials.fromStream(stream);
        } catch (IOException | RuntimeException exception) {
            throw new FcmConfigurationException(String.format(
                    "The FCM credentials file %s (%s) is not a valid service-account JSON key (%s)",
                    file, CREDENTIALS_PROPERTY, exception.getClass().getSimpleName()));
        }
    }

    private static Path toPath(String credentialsPath) {
        try {
            return Path.of(credentialsPath);
        } catch (InvalidPathException exception) {
            throw new FcmConfigurationException(String.format("%s is not a valid path", CREDENTIALS_PROPERTY));
        }
    }

    private static void requireText(String value, String property) {
        if (value == null || value.isBlank()) {
            throw new FcmConfigurationException(String.format(
                    "notifications.push.enabled=true requires %s to be set", property));
        }
    }

    private static int toMillis(Duration timeout) {
        return Math.toIntExact(timeout.toMillis());
    }
}
