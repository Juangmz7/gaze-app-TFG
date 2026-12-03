package com.app.notificationservice.push.application.port;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PushSendResultTest {

    @Test
    void shouldBuildEveryOutcomeThroughItsFactory() {
        assertThat(PushSendResult.sent().status()).isEqualTo(PushSendStatus.SENT);
        assertThat(PushSendResult.retryableFailure("timeout").status()).isEqualTo(PushSendStatus.RETRYABLE_FAILURE);
        assertThat(PushSendResult.invalidToken("unregistered").status()).isEqualTo(PushSendStatus.INVALID_TOKEN);
        assertThat(PushSendResult.permanentFailure("bad payload").status())
                .isEqualTo(PushSendStatus.PERMANENT_FAILURE);
        assertThat(PushSendResult.skipped("push disabled").status()).isEqualTo(PushSendStatus.SKIPPED);
    }

    @Test
    void shouldRequireAReasonForEveryOutcomeButSent() {
        assertThatThrownBy(() -> PushSendResult.retryableFailure(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PushSendResult.invalidToken(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PushSendResult(null, "x")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldKeepTheReasonShort() {
        var result = PushSendResult.permanentFailure("x".repeat(1000));

        assertThat(result.reason()).hasSize(PushSendResult.MAX_REASON_LENGTH);
    }
}
