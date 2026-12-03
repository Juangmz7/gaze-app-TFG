package com.app.notificationservice.push.infrastructure.fcm;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;
import com.app.notificationservice.device.testutil.DeviceTokenMother;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.push.application.port.PushMessage;

import static org.assertj.core.api.Assertions.assertThat;

class FcmMessageBuilderTest {

    private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");
    private static final Duration TTL = Duration.ofHours(24);
    private static final UUID NOTIFICATION_ID = UUID.randomUUID();
    private static final UUID ACTOR_ID = UUID.randomUUID();
    private static final UUID POST_ID = UUID.randomUUID();
    private static final UUID COMMENT_ID = UUID.randomUUID();

    private final FcmMessageBuilder builder = new FcmMessageBuilder(Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void shouldMapEveryPushMessageFieldToTheFcmNotificationDataAndroidAndApnsParts() {
        var token = DeviceTokenMother.fcmToken();
        var collapseKey = String.format("post:%s", POST_ID);
        var data = new LinkedHashMap<String, String>();
        data.put("notificationId", NOTIFICATION_ID.toString());
        data.put("type", NotificationType.COMMENT_LIKE.name());
        data.put("actorId", ACTOR_ID.toString());
        data.put("postId", POST_ID.toString());
        data.put("commentId", COMMENT_ID.toString());

        var json = FcmMessageJson.toJson(builder.build(push(token, collapseKey, 3, data)));

        assertThat(json.path("token").asString()).isEqualTo(token);
        assertThat(json.path("notification").path("title").asString()).isEqualTo("New like");
        assertThat(json.path("notification").path("body").asString()).isEqualTo("alice liked your comment: nice");
        assertThat(fields(json.path("data"))).containsExactlyInAnyOrderEntriesOf(data);
        var android = json.path("android");
        assertThat(android.path("ttl").asString()).isEqualTo("86400s");
        assertThat(android.path("collapse_key").asString()).isEqualTo(collapseKey);
        assertThat(android.path("priority").asString()).isEqualTo("high");
        assertThat(android.path("notification").path("tag").asString()).isEqualTo(collapseKey);
        var apns = json.path("apns");
        assertThat(apns.path("headers").path(FcmMessageBuilder.APNS_EXPIRATION_HEADER).asString())
                .isEqualTo(Long.toString(NOW.plus(TTL).getEpochSecond()));
        assertThat(apns.path("headers").path(FcmMessageBuilder.APNS_COLLAPSE_ID_HEADER).asString())
                .isEqualTo(collapseKey);
        var aps = apns.path("payload").path("aps");
        assertThat(aps.path("badge").asInt()).isEqualTo(3);
        assertThat(aps.path("thread-id").asString()).isEqualTo(collapseKey);
        assertThat(aps.path("sound").asString()).isEqualTo(FcmMessageBuilder.DEFAULT_SOUND);
    }

    @Test
    void shouldOmitTheDataKeysTheNotificationDoesNotHave() {
        var data = Map.of(
                "notificationId", NOTIFICATION_ID.toString(),
                "type", NotificationType.FOLLOW.name(),
                "actorId", ACTOR_ID.toString());

        var json = FcmMessageJson.toJson(builder.build(
                push(DeviceTokenMother.fcmToken(), String.format("user:%s", ACTOR_ID), 1, data)));

        assertThat(fields(json.path("data"))).containsOnlyKeys("notificationId", "type", "actorId");
    }

    @Test
    void shouldSendABadgeOfZeroWhenEverythingIsRead() {
        var json = FcmMessageJson.toJson(builder.build(push(DeviceTokenMother.fcmToken(), "post:1", 0, Map.of())));

        assertThat(json.path("apns").path("payload").path("aps").path("badge").isNumber()).isTrue();
        assertThat(json.path("apns").path("payload").path("aps").path("badge").asInt()).isZero();
    }

    @Test
    void shouldLeaveOutAnApnsCollapseIdLongerThanApnsAccepts() {
        var collapseKey = "k".repeat(FcmMessageBuilder.APNS_COLLAPSE_ID_MAX_BYTES + 1);

        var json = FcmMessageJson.toJson(builder.build(push(DeviceTokenMother.fcmToken(), collapseKey, 1, Map.of())));

        assertThat(json.path("apns").path("headers").has(FcmMessageBuilder.APNS_COLLAPSE_ID_HEADER)).isFalse();
        assertThat(json.path("apns").path("payload").path("aps").path("thread-id").asString()).isEqualTo(collapseKey);
        assertThat(json.path("android").path("collapse_key").asString()).isEqualTo(collapseKey);
    }

    @Test
    void shouldCarryNoUrlOrEmailBeyondWhatThePushMessageHolds() {
        var json = FcmMessageJson.toJson(builder.build(push(DeviceTokenMother.fcmToken(), "post:1", 1, Map.of())));

        assertThat(json.toString()).doesNotContain("http").doesNotContain("@");
    }

    private static PushMessage push(String token, String collapseKey, int badge, Map<String, String> data) {
        return new PushMessage(new DeviceToken(token), DevicePlatform.IOS, "New like", "alice liked your comment: nice",
                badge, collapseKey, data, TTL);
    }

    private static Map<String, String> fields(JsonNode node) {
        var fields = new LinkedHashMap<String, String>();
        node.properties().forEach(entry -> fields.put(entry.getKey(), entry.getValue().asString()));
        return fields;
    }
}
