package com.app.notificationservice.push.infrastructure.config;

import java.time.Duration;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import com.app.notificationservice.push.domain.model.RetryBackoff;

import static org.assertj.core.api.Assertions.assertThat;

class PushPropertiesTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void shouldAcceptTheDefaults() {
        assertThat(validator.validate(new PushProperties())).isEmpty();
    }

    @Test
    void shouldRejectABackOffWhoseMaxIsShorterThanItsInitialOrNotPositive() {
        var properties = new PushProperties();
        properties.getDispatcher().setInitialBackoff(Duration.ofMinutes(10));
        properties.getDispatcher().setMaxBackoff(Duration.ofMinutes(1));

        assertThat(validator.validate(properties)).singleElement()
                .satisfies(violation -> assertThat(violation.getPropertyPath().toString())
                        .isEqualTo("dispatcher.backoffValid"));

        properties.getDispatcher().setInitialBackoff(Duration.ZERO);
        assertThat(validator.validate(properties)).isNotEmpty();
    }

    @Test
    void shouldRejectNonPositiveDurations() {
        var properties = new PushProperties();
        properties.setTtl(Duration.ZERO);
        properties.getDispatcher().setLockTimeout(Duration.ofSeconds(-1));
        properties.getRetention().setPeriod(Duration.ZERO);

        assertThat(validator.validate(properties))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactlyInAnyOrder("ttlPositive", "dispatcher.lockTimeoutPositive", "retention.periodPositive");
    }

    @Test
    void shouldRejectOutOfRangeCounts() {
        var properties = new PushProperties();
        properties.getDispatcher().setBatchSize(0);
        properties.getDispatcher().setMaxAttempts(0);
        properties.getRetention().setMaxBatchesPerRun(0);

        assertThat(validator.validate(properties))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactlyInAnyOrder("dispatcher.batchSize", "dispatcher.maxAttempts",
                        "retention.maxBatchesPerRun");
    }

    @Test
    void shouldTurnThePropertiesIntoTheApplicationPolicies() {
        var properties = new PushProperties();
        properties.setTtl(Duration.ofHours(6));
        properties.getDispatcher().setBatchSize(20);
        properties.getDispatcher().setMaxAttempts(4);
        properties.getDispatcher().setLockTimeout(Duration.ofSeconds(45));
        properties.getDispatcher().setInitialBackoff(Duration.ofSeconds(10));
        properties.getDispatcher().setMaxBackoff(Duration.ofMinutes(2));
        properties.getRetention().setPeriod(Duration.ofDays(3));
        properties.getRetention().setBatchSize(500);
        properties.getRetention().setMaxBatchesPerRun(7);
        var config = new PushConfig();

        var dispatch = config.pushDispatchPolicy(properties);
        var retention = config.pushRetentionPolicy(properties);

        assertThat(dispatch.batchSize()).isEqualTo(20);
        assertThat(dispatch.maxAttempts()).isEqualTo(4);
        assertThat(dispatch.lockTimeout()).isEqualTo(Duration.ofSeconds(45));
        assertThat(dispatch.backoff()).isEqualTo(new RetryBackoff(Duration.ofSeconds(10), Duration.ofMinutes(2)));
        assertThat(dispatch.timeToLive()).isEqualTo(Duration.ofHours(6));
        assertThat(retention.period()).isEqualTo(Duration.ofDays(3));
        assertThat(retention.batchSize()).isEqualTo(500);
        assertThat(retention.maxBatchesPerRun()).isEqualTo(7);
    }
}
