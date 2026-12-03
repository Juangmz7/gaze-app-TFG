package com.app.notificationservice.push.testutil;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * The fake sender, for contexts started with {@code notifications.push.enabled=true} (where the disabled
 * sender does not exist). Every push IT uses the same annotations, so they share one context.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PushTestConfiguration {

    @Bean
    FakePushNotificationSender fakePushNotificationSender() {
        return new FakePushNotificationSender();
    }
}
