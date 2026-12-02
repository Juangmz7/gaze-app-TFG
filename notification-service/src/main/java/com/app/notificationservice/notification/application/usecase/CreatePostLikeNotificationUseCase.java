package com.app.notificationservice.notification.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.content.application.repository.PostReadModelRepository;
import com.app.notificationservice.content.domain.model.PostReadModel;
import com.app.notificationservice.notification.application.commands.CreateNotificationCommand;
import com.app.notificationservice.notification.application.commands.CreatePostLikeNotificationCommand;
import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.ProjectionNotReadyException;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationTarget;

@Slf4j
@Service
@RequiredArgsConstructor
public class CreatePostLikeNotificationUseCase {

    private final PostReadModelRepository postReadModelRepository;
    private final CreateNotificationUseCase createNotificationUseCase;

    @Transactional
    public boolean create(CreatePostLikeNotificationCommand command) {
        var post = resolvePost(command);
        if (post.deleted()) {
            log.info("Skipping POST_LIKE notification: post {} is deleted (target deleted), event: {}, "
                    + "correlationId: {}", command.postId(), command.eventId(), command.correlationId());
            return false;
        }

        return createNotificationUseCase.create(new CreateNotificationCommand(
                command.eventId(),
                command.correlationId(),
                command.occurredAt(),
                NotificationType.POST_LIKE,
                post.ownerId(),
                command.likerId(),
                NotificationTarget.post(command.postId())
        ));
    }

    private PostReadModel resolvePost(CreatePostLikeNotificationCommand command) {
        return postReadModelRepository.findById(command.postId()).orElseThrow(() -> {
            log.info("Post {} not in the read model yet, POST_LIKE will be retried, event: {}, correlationId: {}",
                    command.postId(), command.eventId(), command.correlationId());
            return new ProjectionNotReadyException("post", command.postId());
        });
    }
}
