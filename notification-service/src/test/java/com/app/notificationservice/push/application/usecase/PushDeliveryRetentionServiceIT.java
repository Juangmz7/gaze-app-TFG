package com.app.notificationservice.push.application.usecase;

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
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;
import com.app.notificationservice.push.domain.enums.PushDeliveryStatus;
import com.app.notificationservice.push.infrastructure.config.PushProperties;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;
import com.app.notificationservice.shared.testutil.StoredPushDelivery;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PushDeliveryRetentionServiceIT {

    private static final UUID RECIPIENT_ID = UUID.randomUUID();

    @Autowired
    private PushDeliveryRetentionService pushDeliveryRetentionService;
    @Autowired
    private PushProperties pushProperties;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private NotificationIntegrationSeeder seeder;
    private UUID notificationId;

    @BeforeEach
    void setUp() {
        seeder = new NotificationIntegrationSeeder(jdbcTemplate);
        seeder.reset();
        notificationId = seeder.seedNotification(NotificationType.FOLLOW, RECIPIENT_ID, UUID.randomUUID(),
                NotificationTarget.none(), false);
    }

    @Test
    void shouldDeleteOnlyFinishedDeliveriesOlderThanTheRetentionPeriod() {
        var expired = Instant.now().minus(pushProperties.getRetention().getPeriod()).minus(Duration.ofHours(1));
        var recent = Instant.now().minus(pushProperties.getRetention().getPeriod()).plus(Duration.ofHours(1));
        seed(PushDeliveryStatus.SENT, expired);
        seed(PushDeliveryStatus.FAILED, expired);
        seed(PushDeliveryStatus.SKIPPED, expired);
        var oldPending = seed(PushDeliveryStatus.PENDING, expired);
        var oldProcessing = seed(PushDeliveryStatus.PROCESSING, expired);
        var recentSent = seed(PushDeliveryStatus.SENT, recent);
        var recentFailed = seed(PushDeliveryStatus.FAILED, recent);

        pushDeliveryRetentionService.run();

        assertThat(seeder.pushDeliveries()).extracting(StoredPushDelivery::id)
                .containsExactlyInAnyOrder(oldPending, oldProcessing, recentSent, recentFailed);
    }

    private UUID seed(PushDeliveryStatus status, Instant createdAt) {
        var deviceId = seeder.seedDevice(RECIPIENT_ID, DeviceTokenMother.token(), DevicePlatform.IOS, true);
        return seeder.seedPushDelivery(notificationId, deviceId, status, 1, null, createdAt, createdAt);
    }
}
