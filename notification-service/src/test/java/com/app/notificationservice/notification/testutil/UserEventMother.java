package com.app.notificationservice.notification.testutil;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import com.app.notificationservice.notification.infrastructure.events.UserBioEventPayload;
import com.app.notificationservice.notification.infrastructure.events.UserBlockedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserFollowedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserRegisteredEvent;
import com.app.notificationservice.notification.infrastructure.events.UserUnblockedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserUnfollowedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserUpdatedEvent;

/** Valid social-service events, as its outbox publishes them. */
public final class UserEventMother {

    private UserEventMother() {
    }

    public static UserRegisteredEvent registered(UUID userId, String username) {
        return UserRegisteredEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .userId(userId).username(username).email(username + "@example.com")
                .bio(new UserBioEventPayload("bio", Map.of()))
                .build();
    }

    public static UserUpdatedEvent updated(UUID userId, String username, String pictureUrl, Instant occurredAt) {
        return UserUpdatedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(occurredAt)
                .userId(userId).username(username).email(username + "@example.com")
                .bio(new UserBioEventPayload("bio", Map.of("instagram", "@" + username)))
                .pictureUrl(pictureUrl).accountStatus("ACCEPTED")
                .createdAt(occurredAt.minusSeconds(3600)).updatedAt(occurredAt)
                .build();
    }

    public static UserDeletedEvent deleted(UUID userId) {
        return UserDeletedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now()).userId(userId)
                .build();
    }

    public static UserBlockedEvent blocked(UUID blockerId, UUID blockedId) {
        return UserBlockedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .blockerUserId(blockerId).blockedUserId(blockedId)
                .build();
    }

    public static UserUnblockedEvent unblocked(UUID blockerId, UUID blockedId) {
        return UserUnblockedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .blockerUserId(blockerId).blockedUserId(blockedId)
                .build();
    }

    public static UserFollowedEvent followed(UUID followerId, UUID followedId) {
        return UserFollowedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .followerUserId(followerId).followedUserId(followedId)
                .build();
    }

    public static UserUnfollowedEvent unfollowed(UUID followerId, UUID followedId) {
        return UserUnfollowedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(now())
                .followerUserId(followerId).followedUserId(followedId)
                .build();
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
