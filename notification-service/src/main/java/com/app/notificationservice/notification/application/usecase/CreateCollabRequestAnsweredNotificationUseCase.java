package com.app.notificationservice.notification.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.content.application.repository.CollabReadModelRepository;
import com.app.notificationservice.notification.application.commands.CreateCollabRequestAnsweredNotificationCommand;
import com.app.notificationservice.notification.application.commands.CreateNotificationCommand;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.ProjectionNotReadyException;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;

/** Tells the requester that their join request was accepted or declined. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreateCollabRequestAnsweredNotificationUseCase {

    private final CollabReadModelRepository collabReadModelRepository;
    private final CreateNotificationUseCase createNotificationUseCase;

    @Transactional
    public boolean create(CreateCollabRequestAnsweredNotificationCommand command) {
        var type = command.accepted()
                ? NotificationType.COLLAB_REQUEST_ACCEPTED
                : NotificationType.COLLAB_REQUEST_DECLINED;
        if (isCollabDeleted(command, type)) {
            log.info("Skipping {} notification: collab {} is deleted (target deleted), event: {}, correlationId: {}",
                    type, command.collabId(), command.eventId(), command.correlationId());
            return false;
        }

        return createNotificationUseCase.create(new CreateNotificationCommand(
                command.eventId(),
                command.correlationId(),
                command.occurredAt(),
                type,
                command.requesterId(),
                command.answeredBy(),
                NotificationTarget.collab(command.collabId())
        ));
    }

    private boolean isCollabDeleted(CreateCollabRequestAnsweredNotificationCommand command, NotificationType type) {
        var collab = collabReadModelRepository.findById(command.collabId()).orElseThrow(() -> {
            log.info("Collab {} not in the read model yet, {} will be retried, event: {}, correlationId: {}",
                    command.collabId(), type, command.eventId(), command.correlationId());
            return new ProjectionNotReadyException("collab", command.collabId());
        });
        return collab.deleted();
    }
}
