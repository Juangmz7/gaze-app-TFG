package com.app.notificationservice.notification.infrastructure.controller;

import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.app.notificationservice.notification.application.commands.GetNotificationQuery;
import com.app.notificationservice.notification.application.commands.ListNotificationsQuery;
import com.app.notificationservice.notification.application.commands.MarkNotificationsReadCommand;
import com.app.notificationservice.notification.application.dto.NotificationPage;
import com.app.notificationservice.notification.application.usecase.CountUnreadNotificationsUseCase;
import com.app.notificationservice.notification.application.usecase.GetNotificationUseCase;
import com.app.notificationservice.notification.application.usecase.ListNotificationsUseCase;
import com.app.notificationservice.notification.application.usecase.MarkNotificationsReadUseCase;
import com.app.notificationservice.notification.domain.enums.NotificationFilter;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationGroupId;
import com.app.notificationservice.notification.domain.model.valueobj.NotificationIds;
import com.app.notificationservice.notification.domain.model.valueobj.RecipientId;
import com.app.notificationservice.notification.infrastructure.dto.MarkNotificationsReadRequest;
import com.app.notificationservice.notification.infrastructure.dto.NotificationItemResponse;
import com.app.notificationservice.notification.infrastructure.dto.NotificationPageResponse;
import com.app.notificationservice.notification.infrastructure.dto.UnreadCountResponse;
import com.app.notificationservice.notification.infrastructure.mapper.NotificationResponseMapper;
import com.app.notificationservice.shared.domain.model.pagination.PageLimit;
import com.app.notificationservice.shared.infrastructure.pagination.KeysetCursorCodec;
import com.app.notificationservice.shared.infrastructure.security.SecurityUtils;

/**
 * The caller's inbox. The recipient is always the JWT subject, never a request value. filter, cursor,
 * limit and the ids to mark read are taken as text: a malformed value answers invalid_filter /
 * invalid_cursor / invalid_limit / invalid_notification_ids, not a generic binding error.
 */
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final ListNotificationsUseCase listNotificationsUseCase;
    private final GetNotificationUseCase getNotificationUseCase;
    private final CountUnreadNotificationsUseCase countUnreadNotificationsUseCase;
    private final MarkNotificationsReadUseCase markNotificationsReadUseCase;
    private final NotificationResponseMapper notificationResponseMapper;
    private final KeysetCursorCodec keysetCursorCodec;
    private final SecurityUtils securityUtils;

    @GetMapping
    public ResponseEntity<NotificationPageResponse> listNotifications(
            @RequestParam(name = "filter", required = false) String filter,
            @RequestParam(name = "cursor", required = false) String cursor,
            @RequestParam(name = "limit", required = false) String limit) {
        var query = new ListNotificationsQuery(
                currentRecipientId(),
                NotificationFilter.parseOptional(filter),
                keysetCursorCodec.decode(cursor),
                PageLimit.parseOptional(limit)
        );

        return ResponseEntity.ok(toPageResponse(listNotificationsUseCase.list(query)));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<UnreadCountResponse> countUnread() {
        return ResponseEntity.ok(new UnreadCountResponse(countUnreadNotificationsUseCase.count(currentRecipientId())));
    }

    @GetMapping("/{notificationId}")
    public ResponseEntity<NotificationItemResponse> getNotification(@PathVariable UUID notificationId) {
        var query = new GetNotificationQuery(currentRecipientId(), new NotificationGroupId(notificationId));

        return ResponseEntity.ok(notificationResponseMapper.toResponse(getNotificationUseCase.get(query)));
    }

    @PostMapping("/read")
    public ResponseEntity<UnreadCountResponse> markRead(@RequestBody MarkNotificationsReadRequest request) {
        var command = new MarkNotificationsReadCommand(
                currentRecipientId(),
                NotificationIds.parse(request.ids()),
                request.upTo()
        );

        return ResponseEntity.ok(new UnreadCountResponse(markNotificationsReadUseCase.markRead(command)));
    }

    private NotificationPageResponse toPageResponse(NotificationPage page) {
        return new NotificationPageResponse(
                page.items().stream().map(notificationResponseMapper::toResponse).toList(),
                keysetCursorCodec.encode(page.nextPosition()),
                page.unreadCount()
        );
    }

    private RecipientId currentRecipientId() {
        var currentUserId = securityUtils.getUserId();
        if (currentUserId == null) {
            throw new AuthenticationCredentialsNotFoundException("JWT subject claim is missing or invalid");
        }
        return new RecipientId(currentUserId);
    }
}
