package com.app.notificationservice.user.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserAccountStatusTest {

    @Test
    void shouldReadTheProducerValues() {
        assertThat(UserAccountStatus.fromValue("ACCEPTED")).isEqualTo(UserAccountStatus.ACCEPTED);
        assertThat(UserAccountStatus.fromValue("BANNED")).isEqualTo(UserAccountStatus.BANNED);
        assertThat(UserAccountStatus.fromValue("DELETED")).isEqualTo(UserAccountStatus.DELETED);
    }

    @Test
    void shouldMapAnUnknownOrMissingValueToUnknown() {
        assertThat(UserAccountStatus.fromValue("SUSPENDED")).isEqualTo(UserAccountStatus.UNKNOWN);
        assertThat(UserAccountStatus.fromValue("UNKNOWN")).isEqualTo(UserAccountStatus.UNKNOWN);
        assertThat(UserAccountStatus.fromValue(null)).isEqualTo(UserAccountStatus.UNKNOWN);
    }

    @Test
    void shouldNotifyOnlyAcceptedUsers() {
        assertThat(UserAccountStatus.ACCEPTED.canBeNotified()).isTrue();
        assertThat(UserAccountStatus.BANNED.canBeNotified()).isFalse();
        assertThat(UserAccountStatus.DELETED.canBeNotified()).isFalse();
        assertThat(UserAccountStatus.UNKNOWN.canBeNotified()).isFalse();
    }
}
