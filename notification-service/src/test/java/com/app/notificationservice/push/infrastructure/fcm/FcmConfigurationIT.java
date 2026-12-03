package com.app.notificationservice.push.infrastructure.fcm;

import java.nio.file.Path;
import java.util.List;

import com.google.firebase.FirebaseApp;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import com.app.notificationservice.push.application.port.PushNotificationSender;
import com.app.notificationservice.push.infrastructure.config.PushConfig;
import com.app.notificationservice.push.infrastructure.disabled.DisabledPushNotificationSender;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The real push wiring ({@code PushConfig}, {@code FcmConfig}, property binding and validation) in a Spring
 * context: the enabled switch is decided at startup, and enabled push without usable credentials stops it.
 */
class FcmConfigurationIT {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(PushConfig.class, FcmConfig.class, FirebasePushNotificationSenderFactory.class);

    @TempDir
    private Path tempDir;

    @Test
    void shouldStartWithTheDisabledSenderAndNoFirebaseWhenPushIsDisabled() {
        contextRunner.withPropertyValues("notifications.push.enabled=false").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(PushNotificationSender.class))
                    .isInstanceOf(DisabledPushNotificationSender.class);
            assertThat(context.getBeanNamesForType(FirebaseApp.class)).isEmpty();
            assertThat(context.getBeanFactory().containsSingleton("fcmGateway")).as("gateway created").isFalse();
            assertThat(pushApps()).isEmpty();
        });
    }

    @Test
    void shouldFailAtStartupWhenPushIsEnabledAndTheCredentialsFileIsMissing() {
        var missing = tempDir.resolve("no-such-dir").resolve("fcm-service-account.json");

        contextRunner.withPropertyValues("notifications.push.enabled=true",
                        String.format("notifications.push.fcm.credentials-path=%s", missing),
                        "notifications.push.fcm.project-id=test-project")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).rootCause()
                            .isInstanceOf(FcmConfigurationException.class)
                            .hasMessageContaining(missing.toString())
                            .hasMessageContaining("does not exist or is not readable");
                    assertThat(pushApps()).isEmpty();
                });
    }

    @Test
    void shouldFailAtStartupWhenPushIsEnabledWithoutAnyFcmConfiguration() {
        contextRunner.withPropertyValues("notifications.push.enabled=true").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause()
                    .isInstanceOf(FcmConfigurationException.class)
                    .hasMessageContaining("notifications.push.fcm.project-id");
        });
    }

    @Test
    void shouldRejectAnInvalidTimeoutAtStartup() {
        contextRunner.withPropertyValues("notifications.push.fcm.read-timeout=0s").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause().isInstanceOf(BindValidationException.class)
                    .hasMessageContaining("notifications.push.fcm.read-timeout");
        });
    }

    @Test
    void shouldUseTheFirebaseSenderWhenPushIsEnabled() {
        contextRunner.withUserConfiguration(FakeGatewayConfiguration.class)
                .withPropertyValues("notifications.push.enabled=true").run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(PushNotificationSender.class))
                            .isInstanceOf(FirebasePushNotificationSender.class);
                    assertThat(context.getBeanFactory().containsSingleton("fcmGateway")).isFalse();
                });
    }

    private static List<String> pushApps() {
        return FirebaseApp.getApps().stream().map(FirebaseApp::getName)
                .filter(name -> name.startsWith(FirebaseMessagingGateway.APP_NAME_PREFIX)).toList();
    }

    @Configuration(proxyBeanMethods = false)
    static class FakeGatewayConfiguration {

        @Bean
        @Primary
        RecordingFcmGateway recordingFcmGateway() {
            return new RecordingFcmGateway();
        }
    }
}
