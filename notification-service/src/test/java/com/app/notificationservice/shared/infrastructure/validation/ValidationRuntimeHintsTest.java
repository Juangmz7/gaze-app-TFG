package com.app.notificationservice.shared.infrastructure.validation;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;

import static org.assertj.core.api.Assertions.assertThat;

class ValidationRuntimeHintsTest {

    private final RuntimeHints hints = new RuntimeHints();

    ValidationRuntimeHintsTest() {
        new ValidationRuntimeHints().registerHints(hints, getClass().getClassLoader());
    }

    @Test
    void shouldLetHibernateValidatorInvokeAssertTrueMethodsOfRequestRecords() throws NoSuchMethodException {
        var hasToken = SampleRequest.class.getMethod("hasToken");

        assertThat(RuntimeHintsPredicates.reflection().onMethodInvocation(hasToken)).accepts(hints);
    }

    @Test
    void shouldLetHibernateValidatorInvokeConstrainedRecordAccessors() throws NoSuchMethodException {
        // record component constraints propagate to the accessor, which the validator also reads
        var token = SampleRequest.class.getMethod("token");

        assertThat(RuntimeHintsPredicates.reflection().onMethodInvocation(token)).accepts(hints);
    }

    @Test
    void shouldIgnoreMethodsWithoutConstraints() throws NoSuchMethodException {
        var tokenSuffix = SampleRequest.class.getMethod("tokenSuffix");

        assertThat(ValidationRuntimeHints.constrainedMethods(getClass().getClassLoader())).doesNotContain(tokenSuffix);
    }

    /** Request shape of a future endpoint; found by the scan because the test sources share the base package. */
    record SampleRequest(@NotBlank String token) {

        @AssertTrue(message = "token must not contain spaces")
        public boolean hasToken() {
            return token == null || !token.contains(" ");
        }

        public String tokenSuffix() {
            return token == null ? null : token.substring(Math.max(0, token.length() - 6));
        }
    }
}
