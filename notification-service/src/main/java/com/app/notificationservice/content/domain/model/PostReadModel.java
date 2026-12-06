package com.app.notificationservice.content.domain.model;

import java.util.UUID;

/** What the notification rules need to know about a post. */
public record PostReadModel(UUID postId, UUID ownerId, boolean deleted) {
}
