package com.app.notificationservice.shared.infrastructure.datasource;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;

import com.app.notificationservice.shared.infrastructure.entity.OutboxEvent;
import com.app.notificationservice.shared.infrastructure.entity.ProcessedEvent;
import com.app.notificationservice.shared.infrastructure.outbox.OutboxDestinationResolver;
import com.app.notificationservice.shared.infrastructure.shedlock.ShedLockEntity;

import static org.assertj.core.api.Assertions.assertThat;

class HibernateRuntimeHintsTest {

    private final RuntimeHints hints = new RuntimeHints();

    HibernateRuntimeHintsTest() {
        new HibernateRuntimeHints().registerHints(hints, getClass().getClassLoader());
    }

    @Test
    void shouldFindTheEntitiesOfTheService() {
        assertThat(HibernateRuntimeHints.entities(getClass().getClassLoader()))
                .contains(OutboxEvent.class, ProcessedEvent.class, ShedLockEntity.class);
    }

    @Test
    void shouldLetHibernateInstantiateTheIdArrayOfMultiIdLoading() {
        // MultiIdEntityLoaderArrayParam creates it reflectively while building the session factory
        assertThat(RuntimeHintsPredicates.reflection().onType(UUID[].class)).accepts(hints);
        assertThat(RuntimeHintsPredicates.reflection().onType(String[].class)).accepts(hints);
    }

    @Test
    void shouldLetHibernateInvokeTheOutboxEntityListener() throws NoSuchMethodException {
        // OutboxEvent's @EntityListeners: Hibernate calls its @PrePersist on every outbox insert
        var assignDestination = OutboxDestinationResolver.class.getDeclaredMethod("assignDestination", OutboxEvent.class);

        assertThat(RuntimeHintsPredicates.reflection().onMethodInvocation(assignDestination)).accepts(hints);
    }

    @Test
    void shouldLetHibernateInvokeTheEntityLifecycleCallbacks() throws NoSuchMethodException {
        var outboxOnCreate = OutboxEvent.class.getDeclaredMethod("onCreate");
        var processedOnCreate = ProcessedEvent.class.getDeclaredMethod("onCreate");

        assertThat(RuntimeHintsPredicates.reflection().onMethodInvocation(outboxOnCreate)).accepts(hints);
        assertThat(RuntimeHintsPredicates.reflection().onMethodInvocation(processedOnCreate)).accepts(hints);
    }
}
