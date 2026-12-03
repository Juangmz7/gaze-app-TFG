package com.app.notificationservice.notification.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.notification.application.commands.CreateFollowNotificationCommand;
import com.app.notificationservice.notification.application.commands.CreateNotificationCommand;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;

@Service
@RequiredArgsConstructor
public class CreateFollowNotificationUseCase {

    private final CreateNotificationUseCase createNotificationUseCase;

    @Transactional
    public boolean create(CreateFollowNotificationCommand command) {
        return createNotificationUseCase.create(new CreateNotificationCommand(
                command.eventId(),
                command.correlationId(),
                command.occurredAt(),
                NotificationType.FOLLOW,
                command.followedId(),
                command.followerId(),
                NotificationTarget.none()
        ));
    }
}
