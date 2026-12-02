package com.app.notificationservice.notification.infrastructure.events;

import java.util.Set;
import java.util.UUID;

import lombok.Builder;

/** Mirror of post-command-service's PostMediaEventPayload; mediaType is the producer's MediaType name. */
@Builder
public record PostMediaEventPayload(
        UUID id,
        String url,
        String thumbnailUrl,
        String mediaType,
        Integer duration,
        Set<String> taggedUsers,
        int order
) {
}
