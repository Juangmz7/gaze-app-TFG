package com.app.notificationservice.notification.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.content.application.repository.CollabReadModelRepository;
import com.app.notificationservice.content.domain.model.CollabReadModel;
import com.app.notificationservice.notification.application.commands.CreateCollabRequestNotificationCommand;
import com.app.notificationservice.notification.application.commands.CreateNotificationCommand;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.ProjectionNotReadyException;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;

@Slf4j
@Service
@RequiredArgsConstructor
public class CreateCollabRequestNotificationUseCase {

    private final CollabReadModelRepository collabReadModelRepository;
    private final CreateNotificationUseCase createNotificationUseCase;

    @Transactional
    public boolean create(CreateCollabRequestNotificationCommand command) {
        var collab = resolveCollab(command);
        if (collab.deleted() || collab.ownerId() == null) {
            log.info("Skipping COLLAB_REQUEST notification: collab {} is deleted (target deleted), event: {}, "
                    + "correlationId: {}", command.collabId(), command.eventId(), command.correlationId());
            return false;
        }

        return createNotificationUseCase.create(new CreateNotificationCommand(
                command.eventId(),
                command.correlationId(),
                command.occurredAt(),
                NotificationType.COLLAB_REQUEST,
                collab.ownerId(),
                command.requesterId(),
                NotificationTarget.collab(command.collabId())
        ));
    }

    private CollabReadModel resolveCollab(CreateCollabRequestNotificationCommand command) {
        return collabReadModelRepository.findById(command.collabId()).orElseThrow(() -> {
            log.info("Collab {} not in the read model yet, COLLAB_REQUEST will be retried, event: {}, "
                    + "correlationId: {}", command.collabId(), command.eventId(), command.correlationId());
            return new ProjectionNotReadyException("collab", command.collabId());
        });
    }
}
