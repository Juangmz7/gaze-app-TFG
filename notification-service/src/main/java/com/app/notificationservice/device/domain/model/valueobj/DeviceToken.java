package com.app.notificationservice.device.domain.model.valueobj;

import com.app.notificationservice.device.domain.exception.InvalidDeviceTokenException;

/**
 * The push token a device registers. It is opaque and provider-agnostic: only its shape is checked.
 * The value never appears in messages or in {@link #toString()}; logs use {@link #masked()}.
 *
 * <p>At most {@value #MAX_LENGTH} visible ASCII characters: the token carries a unique B-tree index,
 * whose entries cannot exceed about 2700 bytes in PostgreSQL, and every provider token (FCM, APNs,
 * Expo) is short ASCII.</p>
 */
public record DeviceToken(String value) {

    public static final int MAX_LENGTH = 2048;
    private static final int VISIBLE_SUFFIX_LENGTH = 6;
    private static final char FIRST_VISIBLE_ASCII = '!';
    private static final char LAST_VISIBLE_ASCII = '~';

    public DeviceToken {
        if (value == null || value.isBlank()) {
            throw new InvalidDeviceTokenException("Device token must not be blank");
        }
        if (value.length() > MAX_LENGTH) {
            throw new InvalidDeviceTokenException(
                    String.format("Device token must be at most %d characters", MAX_LENGTH));
        }
        if (value.codePoints().anyMatch(DeviceToken::isWhitespace)) {
            throw new InvalidDeviceTokenException("Device token must not contain whitespace");
        }
        if (value.chars().anyMatch(character -> character < FIRST_VISIBLE_ASCII || character > LAST_VISIBLE_ASCII)) {
            throw new InvalidDeviceTokenException("Device token must contain only visible ASCII characters");
        }
    }

    /** The last characters only, for logs. */
    public String masked() {
        var suffixStart = Math.max(0, value.length() - VISIBLE_SUFFIX_LENGTH);
        return String.format("...%s", value.substring(suffixStart));
    }

    @Override
    public String toString() {
        return String.format("DeviceToken[%s]", masked());
    }

    private static boolean isWhitespace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }
}
