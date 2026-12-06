package com.app.notificationservice.push.infrastructure.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

import com.app.notificationservice.push.application.policy.PushDispatchPolicy;
import com.app.notificationservice.push.application.policy.PushRetentionPolicy;
import com.app.notificationservice.push.application.port.PushNotificationSender;
import com.app.notificationservice.push.domain.model.PushGroupingPolicy;
import com.app.notificationservice.push.domain.model.RetryBackoff;
import com.app.notificationservice.push.infrastructure.disabled.DisabledPushNotificationSender;
import com.app.notificationservice.push.infrastructure.fcm.FirebasePushNotificationSenderFactory;

/**
 * Turns the validated {@code notifications.push.*} properties into the application layer's policies and
 * picks the {@link PushNotificationSender}. The sender is chosen when the bean is created, not with
 * {@code @ConditionalOnProperty}: Spring AOT evaluates conditions when the native image is built (with the
 * default {@code enabled: false}), which would make {@code NOTIFICATIONS_PUSH_ENABLED=true} useless in prod.
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(PushProperties.class)
@ImportRuntimeHints(PushRuntimeHints.class)
public class PushConfig {

    @Bean
    public PushNotificationSender pushNotificationSender(PushProperties pushProperties,
                                                         FirebasePushNotificationSenderFactory firebaseSenderFactory) {
        if (!pushProperties.isEnabled()) {
            log.info("Push disabled (notifications.push.enabled=false): deliveries are closed as SKIPPED");
            return new DisabledPushNotificationSender();
        }
        return firebaseSenderFactory.create();
    }

    @Bean
    public PushDispatchPolicy pushDispatchPolicy(PushProperties pushProperties) {
        var dispatcher = pushProperties.getDispatcher();
        return new PushDispatchPolicy(
                dispatcher.getBatchSize(),
                dispatcher.getMaxAttempts(),
                dispatcher.getLockTimeout(),
                new RetryBackoff(dispatcher.getInitialBackoff(), dispatcher.getMaxBackoff()),
                pushProperties.getTtl()
        );
    }

    @Bean
    public PushRetentionPolicy pushRetentionPolicy(PushProperties pushProperties) {
        var retention = pushProperties.getRetention();
        return new PushRetentionPolicy(
                retention.getPeriod(), retention.getBatchSize(), retention.getMaxBatchesPerRun());
    }

    @Bean
    public PushGroupingPolicy pushGroupingPolicy(PushProperties pushProperties) {
        var grouping = pushProperties.getGrouping();
        return new PushGroupingPolicy(grouping.getQuietPeriod(), grouping.getMaxWait(), grouping.getCooldown());
    }
}
