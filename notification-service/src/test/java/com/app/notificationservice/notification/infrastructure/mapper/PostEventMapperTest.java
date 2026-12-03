package com.app.notificationservice.notification.infrastructure.mapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.app.notificationservice.content.domain.model.PostMedia;
import com.app.notificationservice.notification.domain.model.NotificationRemoval;
import com.app.notificationservice.notification.infrastructure.events.CollabJoinRequestAcceptedEvent;
import com.app.notificationservice.notification.infrastructure.events.CollabJoinRequestDeclinedEvent;
import com.app.notificationservice.notification.infrastructure.events.CommentCreatedEvent;
import com.app.notificationservice.notification.infrastructure.events.CommentUpdatedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostCreatedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostLikeDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.PostMediaEventPayload;

import static org.assertj.core.api.Assertions.assertThat;

class PostEventMapperTest {

    private final PostEventMapper mapper = new PostEventMapperImpl();

    @Test
    void shouldMapAPostToItsOwnerCaptionAndMedia() {
        var event = PostCreatedEvent.builder()
                .id(UUID.randomUUID()).correlationId(UUID.randomUUID()).occurredAt(Instant.now())
                .postId(UUID.randomUUID()).userId(UUID.randomUUID()).description("Sunset")
                .media(List.of(PostMediaEventPayload.builder()
                        .url("https://blob/1.jpg").thumbnailUrl("https://blob/1-thumb.jpg").mediaType("IMAGE").order(0)
                        .build()))
                .build();

        var command = mapper.toCommand(event);

        assertThat(command.eventId()).isEqualTo(event.id());
        assertThat(command.ownerId()).isEqualTo(event.userId());
        assertThat(command.caption()).isEqualTo("Sunset");
        assertThat(command.media()).containsExactly(
                new PostMedia("https://blob/1.jpg", "https://blob/1-thumb.jpg", "IMAGE", 0));
    }

    @Test
    void shouldVersionACreatedCommentByItsUpdatedAtAndFallBackToOccurredAt() {
        var updatedAt = Instant.parse("2026-12-01T10:00:00Z");
        var occurredAt = Instant.parse("2026-12-01T10:00:01Z");
        var withUpdatedAt = CommentCreatedEvent.builder().id(UUID.randomUUID()).occurredAt(occurredAt)
                .updatedAt(updatedAt).build();
        var withoutUpdatedAt = CommentCreatedEvent.builder().id(UUID.randomUUID()).occurredAt(occurredAt).build();

        assertThat(mapper.toSyncCommand(withUpdatedAt).version()).isEqualTo(updatedAt);
        assertThat(mapper.toSyncCommand(withoutUpdatedAt).version()).isEqualTo(occurredAt);
    }

    @Test
    void shouldTakeTheIdsOfAnUpdatedCommentFromTheMessageAndItsVersionFromUpdatedAt() {
        var eventId = UUID.randomUUID();
        var correlationId = UUID.randomUUID();
        var event = CommentUpdatedEvent.builder().commentId(UUID.randomUUID()).postId(UUID.randomUUID())
                .userId(UUID.randomUUID()).content("edited").updatedAt(Instant.parse("2026-12-01T11:00:00Z")).build();

        var command = mapper.toCommand(event, eventId, correlationId);

        assertThat(command.eventId()).isEqualTo(eventId);
        assertThat(command.correlationId()).isEqualTo(correlationId);
        assertThat(command.authorId()).isEqualTo(event.userId());
        assertThat(command.version()).isEqualTo(event.updatedAt());
    }

    @Test
    void shouldTellAcceptedFromDeclinedRequestsAndRemoveTheOwnersRequestNotification() {
        var accepted = CollabJoinRequestAcceptedEvent.builder().id(UUID.randomUUID()).collabId(UUID.randomUUID())
                .userId(UUID.randomUUID()).acceptedBy(UUID.randomUUID()).build();
        var declined = CollabJoinRequestDeclinedEvent.builder().id(UUID.randomUUID()).collabId(UUID.randomUUID())
                .userId(UUID.randomUUID()).declinedBy(UUID.randomUUID()).build();

        assertThat(mapper.toCommand(accepted).accepted()).isTrue();
        assertThat(mapper.toCommand(accepted).answeredBy()).isEqualTo(accepted.acceptedBy());
        assertThat(mapper.toCommand(declined).accepted()).isFalse();
        assertThat(mapper.toCommand(declined).answeredBy()).isEqualTo(declined.declinedBy());
        assertThat(mapper.toRemoveNotificationsCommand(accepted).removal())
                .isEqualTo(NotificationRemoval.collabRequest(accepted.userId(), accepted.collabId()));
    }

    @Test
    void shouldRemoveTheLikeOfTheUnliker() {
        var event = PostLikeDeletedEvent.builder().id(UUID.randomUUID()).correlationId(UUID.randomUUID())
                .postId(UUID.randomUUID()).userId(UUID.randomUUID()).build();

        var command = mapper.toRemoveNotificationsCommand(event);

        assertThat(command.eventId()).isEqualTo(event.id());
        assertThat(command.removal()).isEqualTo(NotificationRemoval.postLike(event.userId(), event.postId()));
    }
}
