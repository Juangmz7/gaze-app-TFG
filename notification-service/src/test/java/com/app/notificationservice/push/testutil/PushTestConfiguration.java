package com.app.notificationservice.push.testutil;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * The fake sender, injected instead of the one {@code PushConfig} picks ({@code @Primary}): the contexts keep
 * {@code notifications.push.enabled=false}, so no Firebase configuration is needed. Every push IT uses the
 * same annotations, so they share one context.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PushTestConfiguration {

    @Bean
    @Primary
    FakePushNotificationSender fakePushNotificationSender() {
        return new FakePushNotificationSender();
    }
}
