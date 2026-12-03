package com.app.notificationservice.notification.infrastructure.repository;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import com.app.notificationservice.notification.application.dto.RemovedNotifications;
import com.app.notificationservice.notification.application.repository.NotificationRepository;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.Notification;
import com.app.notificationservice.notification.domain.model.NotificationRemoval;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationId;

@Repository
@RequiredArgsConstructor
public class NotificationRepositoryImpl implements NotificationRepository {

    private final NotificationJpaRepository notificationJpaRepository;

    @Override
    public boolean insertIfAbsent(Notification notification) {
        return notificationJpaRepository.insertIfAbsent(
                notification.id().value(),
                notification.recipientId().value(),
                notification.actorId().value(),
                notification.type().name(),
                notification.target().postId(),
                notification.target().commentId(),
                notification.target().collabId(),
                notification.dedupKey(),
                notification.sourceEventId().value(),
                notification.createdAt()
        ) > 0;
    }

    @Override
    public void assignGroup(NotificationId notificationId, NotificationGroupId groupId) {
        notificationJpaRepository.assignGroup(notificationId.value(), groupId.value());
    }

    @Override
    public RemovedNotifications remove(NotificationRemoval removal) {
        return toRemovedNotifications(deleteReturningGroupIds(removal));
    }

    private List<UUID> deleteReturningGroupIds(NotificationRemoval removal) {
        return switch (removal) {
            case NotificationRemoval.ByActorOnPost byPost -> notificationJpaRepository.deleteByTypeAndActorAndPost(
                    byPost.type().name(), byPost.actorId(), byPost.postId());
            case NotificationRemoval.ByActorOnComment byComment ->
                    notificationJpaRepository.deleteByTypeAndActorAndComment(
                            byComment.type().name(), byComment.actorId(), byComment.commentId());
            case NotificationRemoval.ByActorOnCollab byCollab ->
                    notificationJpaRepository.deleteByTypeAndActorAndCollab(
                            byCollab.type().name(), byCollab.actorId(), byCollab.collabId());
            case NotificationRemoval.ByActorToRecipient toRecipient ->
                    notificationJpaRepository.deleteByTypeAndActorAndRecipient(
                            toRecipient.type().name(), toRecipient.actorId(), toRecipient.recipientId());
            case NotificationRemoval.ByPost post -> notificationJpaRepository.deleteByPost(post.postId());
            case NotificationRemoval.ByComment comment -> notificationJpaRepository.deleteByCommentAndReplies(
                    comment.commentId(), NotificationType.COMMENT_REPLY.name());
            case NotificationRemoval.ByCollab collab -> notificationJpaRepository.deleteByCollab(collab.collabId());
            case NotificationRemoval.ByUser user -> notificationJpaRepository.deleteByUser(user.userId());
            case NotificationRemoval.BetweenUsers between -> notificationJpaRepository.deleteBetweenUsers(
                    between.userId(), between.otherUserId());
        };
    }

    private static RemovedNotifications toRemovedNotifications(List<UUID> groupIdsOfDeletedRows) {
        var groupIds = groupIdsOfDeletedRows.stream()
                .filter(Objects::nonNull)
                .map(NotificationGroupId::new)
                .collect(Collectors.toUnmodifiableSet());
        return new RemovedNotifications(groupIdsOfDeletedRows.size(), groupIds);
    }
}
