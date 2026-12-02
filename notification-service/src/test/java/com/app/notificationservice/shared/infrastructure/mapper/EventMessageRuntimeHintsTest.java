package com.app.notificationservice.shared.infrastructure.mapper;

import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;

import com.app.notificationservice.shared.testutil.TestOutboxEvent;

import static org.assertj.core.api.Assertions.assertThat;

class EventMessageRuntimeHintsTest {

    private final RuntimeHints hints = new RuntimeHints();

    EventMessageRuntimeHintsTest() {
        new EventMessageRuntimeHints().registerHints(hints, getClass().getClassLoader());
    }

    @Test
    void shouldFindEveryEventMessageOfTheServiceOnTheClasspath() {
        // TestOutboxEvent lives in the test sources, which share the base package
        assertThat(EventMessageRuntimeHints.eventMessageTypes(getClass().getClassLoader()))
                .contains(TestOutboxEvent.class);
    }

    @Test
    void shouldLetJacksonReadTheRecordComponentsOfTheOutboxEvents() throws NoSuchMethodException {
        assertThat(RuntimeHintsPredicates.reflection()
                .onMethodInvocation(TestOutboxEvent.class.getMethod("message"))).accepts(hints);
        assertThat(RuntimeHintsPredicates.reflection()
                .onMethodInvocation(TestOutboxEvent.class.getMethod("correlationId"))).accepts(hints);
    }
}
