package com.app.notificationservice.notification.infrastructure.repository;

import java.util.List;
import java.util.Optional;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.stereotype.Repository;

import com.app.notificationservice.notification.application.dto.NotificationView;
import com.app.notificationservice.notification.application.repository.NotificationInboxRepository;
import com.app.notificationservice.notification.domain.enums.NotificationFilter;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.notification.infrastructure.mapper.NotificationInboxMapper;
import com.app.notificationservice.shared.domain.model.pagination.KeysetPosition;

@Repository
@RequiredArgsConstructor
@ImportRuntimeHints(NotificationInboxRuntimeHints.class)
public class NotificationInboxRepositoryImpl implements NotificationInboxRepository {

    private final NotificationGroupJpaRepository notificationGroupJpaRepository;
    private final NotificationInboxMapper notificationInboxMapper;

    @Override
    public List<NotificationView> findPage(
            RecipientId recipientId,
            NotificationFilter filter,
            KeysetPosition after,
            int fetchSize) {
        var category = filter.category().map(Enum::name);
        var recipient = recipientId.value();
        List<NotificationGroupJpaRepository.NotificationInboxItemProjection> rows;
        if (category.isEmpty()) {
            rows = after == null
                    ? notificationGroupJpaRepository.findInboxFirstPage(recipient, fetchSize)
                    : notificationGroupJpaRepository.findInboxPageAfter(
                            recipient, after.sortedAt(), after.id(), fetchSize);
        } else {
            rows = after == null
                    ? notificationGroupJpaRepository.findInboxFirstPageByCategory(recipient, category.get(), fetchSize)
                    : notificationGroupJpaRepository.findInboxPageAfterByCategory(
                            recipient, category.get(), after.sortedAt(), after.id(), fetchSize);
        }
        return rows.stream().map(notificationInboxMapper::toView).toList();
    }

    @Override
    public Optional<NotificationView> findItem(RecipientId recipientId, NotificationGroupId notificationId) {
        return notificationGroupJpaRepository.findInboxItem(recipientId.value(), notificationId.value())
                .map(notificationInboxMapper::toView);
    }

    @Override
    public long countUnread(RecipientId recipientId) {
        return notificationGroupJpaRepository.countUnread(recipientId.value());
    }
}
