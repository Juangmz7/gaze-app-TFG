package com.app.notificationservice.push.infrastructure.fcm;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.context.annotation.Lazy;

/**
 * The gateway is lazy rather than conditional: the native image fixes bean definitions at build time, so
 * the definition always exists and is only instantiated when push is enabled at runtime.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(FcmProperties.class)
@ImportRuntimeHints(FcmRuntimeHints.class)
class FcmConfig {

    @Lazy
    @Bean(destroyMethod = "close")
    FirebaseMessagingGateway fcmGateway(FcmProperties fcmProperties) {
        return new FirebaseMessagingGateway(FirebaseOptionsFactory.fromProperties(fcmProperties));
    }
}
