package com.app.notificationservice.notification.infrastructure.repository;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import com.app.notificationservice.notification.application.repository.NotificationGroupRepository;
import com.app.notificationservice.notification.domain.model.Notification;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationIds;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;

@Repository
@RequiredArgsConstructor
public class NotificationGroupRepositoryImpl implements NotificationGroupRepository {

    private final NotificationGroupJpaRepository notificationGroupJpaRepository;

    @Override
    public NotificationGroupId upsertFor(Notification notification) {
        var target = notification.target();
        return new NotificationGroupId(notificationGroupJpaRepository.upsert(
                UUID.randomUUID(),
                notification.recipientId().value(),
                notification.type().name(),
                notification.type().category().name(),
                notification.groupKey().value(),
                target.postId(),
                target.commentId(),
                target.collabId(),
                notification.id().value(),
                notification.actorId().value(),
                notification.createdAt()
        ));
    }

    @Override
    public void recomputeAfterNewActivity(NotificationGroupId groupId) {
        notificationGroupJpaRepository.recompute(new UUID[] {groupId.value()}, true);
    }

    @Override
    public int recomputeAfterRemoval(Set<NotificationGroupId> groupIds) {
        if (groupIds.isEmpty()) {
            return 0;
        }
        var ids = groupIds.stream().map(NotificationGroupId::value).toArray(UUID[]::new);
        notificationGroupJpaRepository.lockAll(ids);
        notificationGroupJpaRepository.recompute(ids, false);
        return notificationGroupJpaRepository.deleteEmpty(ids);
    }

    @Override
    public int markRead(RecipientId recipientId, NotificationIds ids, Instant upTo, Instant readAt) {
        var groupIds = ids.values().stream().map(NotificationGroupId::value).toArray(UUID[]::new);
        return notificationGroupJpaRepository.markRead(recipientId.value(), groupIds, upTo, readAt);
    }
}
