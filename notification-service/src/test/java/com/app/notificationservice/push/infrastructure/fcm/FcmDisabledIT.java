package com.app.notificationservice.push.infrastructure.fcm;

import com.google.firebase.FirebaseApp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.push.application.port.PushNotificationSender;
import com.app.notificationservice.push.infrastructure.disabled.DisabledPushNotificationSender;

import static org.assertj.core.api.Assertions.assertThat;

/** The whole application with the default configuration: push disabled and no Firebase configuration at all. */
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class FcmDisabledIT {

    @Autowired
    private ConfigurableApplicationContext context;
    @Autowired
    private PushNotificationSender pushNotificationSender;
    @Autowired
    private FcmProperties fcmProperties;

    @Test
    void shouldStartWithoutFirebaseOrCredentials() {
        assertThat(fcmProperties.getCredentialsPath()).isBlank();
        assertThat(pushNotificationSender).isInstanceOf(DisabledPushNotificationSender.class);
        assertThat(context.getBeanNamesForType(FirebaseApp.class)).isEmpty();
        assertThat(context.getBeanFactory().containsSingleton("fcmGateway")).as("gateway created").isFalse();
        assertThat(FirebaseApp.getApps()).extracting(FirebaseApp::getName)
                .noneMatch(name -> name.startsWith(FirebaseMessagingGateway.APP_NAME_PREFIX));
    }
}
