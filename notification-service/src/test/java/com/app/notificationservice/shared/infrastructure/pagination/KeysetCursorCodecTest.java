package com.app.notificationservice.shared.infrastructure.pagination;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.app.notificationservice.shared.domain.exception.InvalidCursorException;
import com.app.notificationservice.shared.domain.model.pagination.KeysetPosition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KeysetCursorCodecTest {

    private static final UUID ID = UUID.fromString("0b6e7b52-1f0e-4a43-9a52-7d4b1b0d3c11");

    private final KeysetCursorCodec codec = new KeysetCursorCodec();

    @Test
    void shouldRoundTripAPositionWithMicrosecondPrecision() {
        var position = new KeysetPosition(Instant.parse("2026-12-01T10:15:30.123456Z"), ID);

        var cursor = codec.encode(position);

        assertThat(cursor).doesNotContain("=", "+", "/");
        assertThat(codec.decode(cursor)).isEqualTo(position);
    }

    @Test
    void shouldTreatAnAbsentCursorAsTheFirstPageAndNoPositionAsNoCursor() {
        assertThat(codec.decode(null)).isNull();
        assertThat(codec.encode(null)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "not-base64!", "%%%", "YWJj"})
    void shouldRejectMalformedCursors(String cursor) {
        assertThatThrownBy(() -> codec.decode(cursor)).isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void shouldRejectCursorsThatDecodeToSomethingElseThanAPosition() {
        assertThatThrownBy(() -> codec.decode(encoded("2026-12-01T10:00:00Z")))
                .isInstanceOf(InvalidCursorException.class);
        assertThatThrownBy(() -> codec.decode(encoded("2026-12-01T10:00:00Z|" + ID + "|x")))
                .isInstanceOf(InvalidCursorException.class);
        assertThatThrownBy(() -> codec.decode(encoded("yesterday|" + ID)))
                .isInstanceOf(InvalidCursorException.class);
        assertThatThrownBy(() -> codec.decode(encoded("2026-12-01T10:00:00Z|1-1-1-1-1")))
                .isInstanceOf(InvalidCursorException.class);
        assertThatThrownBy(() -> codec.decode(encoded("|" + ID)))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void shouldRejectTimestampsPostgresqlCannotHold() {
        assertThatThrownBy(() -> codec.decode(encoded("+100000-01-01T00:00:00Z|" + ID)))
                .isInstanceOf(InvalidCursorException.class);
        assertThatThrownBy(() -> codec.decode(encoded("-0001-01-01T00:00:00Z|" + ID)))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void shouldRejectOverlongCursors() {
        assertThatThrownBy(() -> codec.decode("a".repeat(257))).isInstanceOf(InvalidCursorException.class);
    }

    private static String encoded(String raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }
}
