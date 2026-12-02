package com.app.notificationservice.push.infrastructure.fcm;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.time.Duration;

import com.google.auth.oauth2.ServiceAccountCredentials;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Never creates a service-account key, not even a dummy one: only missing, blank or non-key files. */
class FirebaseOptionsFactoryTest {

    @TempDir
    private Path tempDir;

    @Test
    void shouldFailFastWhenTheCredentialsFileDoesNotExist() {
        var missing = tempDir.resolve("missing").resolve("fcm-service-account.json");

        assertThatThrownBy(() -> FirebaseOptionsFactory.fromProperties(properties(missing.toString())))
                .isInstanceOf(FcmConfigurationException.class)
                .hasMessageContaining(missing.toString())
                .hasMessageContaining("notifications.push.fcm.credentials-path")
                .hasMessageContaining("does not exist or is not readable");
    }

    @Test
    void shouldFailFastWhenTheCredentialsPathIsBlank() {
        assertThatThrownBy(() -> FirebaseOptionsFactory.fromProperties(properties(" ")))
                .isInstanceOf(FcmConfigurationException.class)
                .hasMessageContaining("requires notifications.push.fcm.credentials-path");
    }

    @Test
    void shouldFailFastWhenTheCredentialsPathIsADirectory() {
        assertThatThrownBy(() -> FirebaseOptionsFactory.fromProperties(properties(tempDir.toString())))
                .isInstanceOf(FcmConfigurationException.class)
                .hasMessageContaining("does not exist or is not readable");
    }

    @Test
    void shouldFailFastWithoutQuotingTheFileWhenItIsNotAServiceAccountKey() throws IOException {
        var notAKey = Files.writeString(tempDir.resolve("not-a-key.txt"), "plain text, not a credential");

        assertThatThrownBy(() -> FirebaseOptionsFactory.fromProperties(properties(notAKey.toString())))
                .isInstanceOf(FcmConfigurationException.class)
                .hasMessageContaining("is not a valid service-account JSON key")
                .hasMessageNotContaining("plain text")
                .hasNoCause();
    }

    @Test
    void shouldFailFastWhenTheProjectIdIsBlank() {
        var properties = properties(tempDir.resolve("fcm.json").toString());
        properties.setProjectId("");

        assertThatThrownBy(() -> FirebaseOptionsFactory.fromProperties(properties))
                .isInstanceOf(FcmConfigurationException.class)
                .hasMessageContaining("notifications.push.fcm.project-id");
    }

    @Test
    void shouldPassTheProjectAndTheTimeoutsToFirebase() {
        var properties = properties("unused");
        properties.setConnectTimeout(Duration.ofSeconds(3));
        properties.setReadTimeout(Duration.ofSeconds(7));

        var options = FirebaseOptionsFactory.options(properties, MockFcmBackend.credentials()).build();

        assertThat(options.getProjectId()).isEqualTo(MockFcmBackend.PROJECT_ID);
        assertThat(options.getConnectTimeout()).isEqualTo(3000);
        assertThat(options.getReadTimeout()).isEqualTo(7000);
        assertThat(options.getWriteTimeout()).isEqualTo(7000);
    }

    @Test
    void shouldFailFastWhenTheProjectIdDoesNotMatchTheServiceAccountKey() throws Exception {
        var credentials = serviceAccount("gaze-app-dev");

        assertThatThrownBy(() -> FirebaseOptionsFactory.requireMatchingProject("CHANGE_ME-project", credentials))
                .isInstanceOf(FcmConfigurationException.class)
                .hasMessageContaining("notifications.push.fcm.project-id")
                .hasMessageContaining("CHANGE_ME-project")
                .hasMessageContaining("gaze-app-dev");
    }

    @Test
    void shouldAcceptAProjectIdMatchingTheServiceAccountKeyOrAKeyWithoutProject() throws Exception {
        var sameProject = serviceAccount("gaze-app-dev");
        var noProject = serviceAccount(null);
        var accessTokenOnly = MockFcmBackend.credentials();

        assertThatCode(() -> FirebaseOptionsFactory.requireMatchingProject("gaze-app-dev", sameProject))
                .doesNotThrowAnyException();
        assertThatCode(() -> FirebaseOptionsFactory.requireMatchingProject("gaze-app-dev", noProject))
                .doesNotThrowAnyException();
        assertThatCode(() -> FirebaseOptionsFactory.requireMatchingProject("gaze-app-dev", accessTokenOnly))
                .doesNotThrowAnyException();
    }

    /** In-memory credentials with a freshly generated key: no JSON key file is ever written. */
    private static ServiceAccountCredentials serviceAccount(String projectId) throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return ServiceAccountCredentials.newBuilder()
                .setClientEmail("push@test.iam.gserviceaccount.com")
                .setPrivateKey(generator.generateKeyPair().getPrivate())
                .setPrivateKeyId("test-key-id")
                .setProjectId(projectId)
                .build();
    }

    private static FcmProperties properties(String credentialsPath) {
        var properties = new FcmProperties();
        properties.setCredentialsPath(credentialsPath);
        properties.setProjectId(MockFcmBackend.PROJECT_ID);
        return properties;
    }
}
