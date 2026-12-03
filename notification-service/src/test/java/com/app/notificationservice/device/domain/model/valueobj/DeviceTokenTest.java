package com.app.notificationservice.device.domain.model.valueobj;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.app.notificationservice.device.domain.exception.InvalidDeviceTokenException;
import com.app.notificationservice.device.testutil.DeviceTokenMother;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeviceTokenTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   ", "\t", "\n"})
    void shouldRejectABlankToken(String value) {
        assertThatThrownBy(() -> new DeviceToken(value))
                .isInstanceOf(InvalidDeviceTokenException.class)
                .hasMessage("Device token must not be blank");
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc def", "abc\tdef", "abc\ndef", "abc def", "abc def", " abc"})
    void shouldRejectATokenWithWhitespace(String value) {
        assertThatThrownBy(() -> new DeviceToken(value))
                .isInstanceOf(InvalidDeviceTokenException.class)
                .hasMessage("Device token must not contain whitespace");
    }

    @Test
    void shouldRejectAnOversizedToken() {
        assertThatThrownBy(() -> new DeviceToken(DeviceTokenMother.oversizedToken()))
                .isInstanceOf(InvalidDeviceTokenException.class)
                .hasMessage("Device token must be at most 2048 characters");
    }

    @ParameterizedTest
    @ValueSource(strings = {"töken", "token\u0000", "token\u007F", "😀token"})
    void shouldRejectATokenWithCharactersOutsideVisibleAscii(String value) {
        assertThatThrownBy(() -> new DeviceToken(value))
                .isInstanceOf(InvalidDeviceTokenException.class)
                .hasMessage("Device token must contain only visible ASCII characters");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ExponentPushToken[xxxxxxxxxxxxxxxxxxxxxx]",
            "fGh1:APA91bH-abc_DEF.123~",
            "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08"
    })
    void shouldAcceptProviderShapedTokens(String value) {
        assertThat(new DeviceToken(value).value()).isEqualTo(value);
    }

    @Test
    void shouldAcceptATokenOfExactlyTheMaxLength() {
        assertThat(new DeviceToken(DeviceTokenMother.maxLengthToken()).value()).hasSize(DeviceToken.MAX_LENGTH);
    }

    @Test
    void shouldOnlyExposeTheLastSixCharactersInMaskedAndToString() {
        var token = new DeviceToken("ExponentPushToken[secretpart123456]");

        assertThat(token.masked()).isEqualTo("...23456]");
        assertThat(token.toString()).isEqualTo("DeviceToken[...23456]]").doesNotContain("secretpart");
    }

    @Test
    void shouldMaskAShortTokenWithoutFailing() {
        assertThat(new DeviceToken("abc").masked()).isEqualTo("...abc");
    }
}
