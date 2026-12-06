package com.app.notificationservice.push.infrastructure.fcm;

import java.io.IOException;
import java.io.UncheckedIOException;

import com.google.api.client.json.gson.GsonFactory;
import com.google.firebase.messaging.Message;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A {@link Message} as the SDK writes it into the FCM request body ({@code {"message": ...}}). */
final class FcmMessageJson {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private FcmMessageJson() {
    }

    static JsonNode toJson(Message message) {
        try {
            return JSON_MAPPER.readTree(GsonFactory.getDefaultInstance().toString(message));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    static JsonNode readTree(String json) {
        return JSON_MAPPER.readTree(json);
    }
}
