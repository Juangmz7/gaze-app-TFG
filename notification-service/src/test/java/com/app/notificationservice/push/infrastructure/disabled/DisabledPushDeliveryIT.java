package com.app.notificationservice.push.infrastructure.disabled;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.testutil.DeviceTokenMother;
import com.app.notificationservice.notification.application.commands.CreateNotificationCommand;
import com.app.notificationservice.notification.application.usecase.CreateNotificationUseCase;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.push.application.port.PushNotificationSender;
import com.app.notificationservice.push.domain.enums.PushDeliveryStatus;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** The default configuration (no provider): the application starts and closes every delivery as SKIPPED. */
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class DisabledPushDeliveryIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final UUID RECIPIENT_ID = UUID.randomUUID();

    @Autowired
    private PushNotificationSender pushNotificationSender;
    @Autowired
    private CreateNotificationUseCase createNotificationUseCase;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private NotificationIntegrationSeeder seeder;

    @BeforeEach
    void setUp() {
        seeder = new NotificationIntegrationSeeder(jdbcTemplate);
        seeder.reset();
    }

    @Test
    void shouldStartWithTheDisabledSenderAndNoProviderConfiguration() {
        assertThat(pushNotificationSender).isInstanceOf(DisabledPushNotificationSender.class);
    }

    @Test
    void shouldCloseTheDeliveriesOfANewNotificationAsSkippedWithoutAProviderCall() {
        seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.IOS, true);

        createNotificationUseCase.create(new CreateNotificationCommand(UUID.randomUUID(), UUID.randomUUID(),
                Instant.now(), NotificationType.FOLLOW, RECIPIENT_ID, UUID.randomUUID(), NotificationTarget.none()));

        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(seeder.pushDeliveries())
                .singleElement()
                .satisfies(delivery -> {
                    assertThat(delivery.status()).isEqualTo(PushDeliveryStatus.SKIPPED);
                    assertThat(delivery.lastError()).isEqualTo(DisabledPushNotificationSender.REASON);
                    assertThat(delivery.sentAt()).isNull();
                }));
    }
}
