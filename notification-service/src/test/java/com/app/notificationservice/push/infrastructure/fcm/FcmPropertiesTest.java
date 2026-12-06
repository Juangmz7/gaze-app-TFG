package com.app.notificationservice.push.infrastructure.fcm;

import java.time.Duration;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FcmPropertiesTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void shouldAcceptTheDefaultsWithoutCredentialsBecausePushIsDisabledByDefault() {
        var properties = new FcmProperties();

        assertThat(validator.validate(properties)).isEmpty();
        assertThat(properties.getCredentialsPath()).isEmpty();
        assertThat(properties.getConnectTimeout()).isPositive();
        assertThat(properties.getReadTimeout()).isPositive();
    }

    @Test
    void shouldRejectTimeoutsThatAreNotPositive() {
        var properties = new FcmProperties();
        properties.setConnectTimeout(Duration.ZERO);
        properties.setReadTimeout(Duration.ofSeconds(-1));

        assertThat(validator.validate(properties))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactlyInAnyOrder("connectTimeoutValid", "readTimeoutValid");
    }

    @Test
    void shouldRejectTimeoutsLongerThanFirebaseCanTake() {
        var properties = new FcmProperties();
        properties.setReadTimeout(Duration.ofMillis(Integer.MAX_VALUE + 1L));

        assertThat(validator.validate(properties))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactly("readTimeoutValid");
    }
}
