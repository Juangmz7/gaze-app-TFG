package com.app.notificationservice.shared.infrastructure.rabbitmq.config;

import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;

import com.app.notificationservice.notification.infrastructure.events.CommentUpdatedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostCreatedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostMediaEventPayload;

import static org.assertj.core.api.Assertions.assertThat;

class ConsumedEventRuntimeHintsTest {

    private final RuntimeHints hints = new RuntimeHints();

    ConsumedEventRuntimeHintsTest() {
        new ConsumedEventRuntimeHints().registerHints(hints, getClass().getClassLoader());
    }

    @Test
    void shouldLetJacksonBuildTheEventWithoutEnvelope() throws NoSuchMethodException {
        assertThat(RuntimeHintsPredicates.reflection()
                .onMethodInvocation(CommentUpdatedEvent.class.getMethod("updatedAt"))).accepts(hints);
    }

    @Test
    void shouldRegisterTheNestedPayloadsOfTheConsumedEvents() throws NoSuchMethodException {
        assertThat(RuntimeHintsPredicates.reflection()
                .onMethodInvocation(PostCreatedEvent.class.getMethod("media"))).accepts(hints);
        assertThat(RuntimeHintsPredicates.reflection()
                .onMethodInvocation(PostMediaEventPayload.class.getMethod("thumbnailUrl"))).accepts(hints);
    }
}
