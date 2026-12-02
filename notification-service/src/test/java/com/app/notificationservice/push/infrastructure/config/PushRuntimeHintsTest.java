package com.app.notificationservice.push.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;

import static org.assertj.core.api.Assertions.assertThat;

class PushRuntimeHintsTest {

    @Test
    void shouldShipTheClassFileOfTheDeliveryViewProjection() {
        var hints = new RuntimeHints();

        new PushRuntimeHints().registerHints(hints, getClass().getClassLoader());

        assertThat(RuntimeHintsPredicates.resource().forResource(
                "com/app/notificationservice/push/infrastructure/repository/"
                        + "PushDeliveryJpaRepository$PushDeliveryViewProjection.class")).accepts(hints);
    }
}
