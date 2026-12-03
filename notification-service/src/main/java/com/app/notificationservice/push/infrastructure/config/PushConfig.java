package com.app.notificationservice.push.infrastructure.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

import com.app.notificationservice.push.application.policy.PushDispatchPolicy;
import com.app.notificationservice.push.application.policy.PushRetentionPolicy;
import com.app.notificationservice.push.domain.model.RetryBackoff;

/** Turns the validated {@code notifications.push.*} properties into the application layer's policies. */
@Configuration
@EnableConfigurationProperties(PushProperties.class)
@ImportRuntimeHints(PushRuntimeHints.class)
public class PushConfig {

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
}
