package com.app.notificationservice.notification.infrastructure.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import com.app.notificationservice.notification.application.commands.CreateFollowNotificationCommand;
import com.app.notificationservice.notification.application.commands.RemoveNotificationsCommand;
import com.app.notificationservice.notification.domain.model.NotificationRemoval;
import com.app.notificationservice.notification.infrastructure.events.UserBlockedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserDeletedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserFollowedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserRegisteredEvent;
import com.app.notificationservice.notification.infrastructure.events.UserUnblockedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserUnfollowedEvent;
import com.app.notificationservice.notification.infrastructure.events.UserUpdatedEvent;
import com.app.notificationservice.user.application.commands.BlockUserCommand;
import com.app.notificationservice.user.application.commands.DeleteUserCommand;
import com.app.notificationservice.user.application.commands.RegisterUserCommand;
import com.app.notificationservice.user.application.commands.UnblockUserCommand;
import com.app.notificationservice.user.application.commands.UpdateUserCommand;

/** social-service events (x.user.events) to application commands. */
@Mapper(componentModel = "spring", imports = NotificationRemoval.class)
public interface UserEventMapper {

    @Mapping(target = "eventId", source = "id")
    RegisterUserCommand toCommand(UserRegisteredEvent event);

    @Mapping(target = "eventId", source = "id")
    UpdateUserCommand toCommand(UserUpdatedEvent event);

    @Mapping(target = "eventId", source = "id")
    DeleteUserCommand toCommand(UserDeletedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "blockerId", source = "blockerUserId")
    @Mapping(target = "blockedId", source = "blockedUserId")
    BlockUserCommand toCommand(UserBlockedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "blockerId", source = "blockerUserId")
    @Mapping(target = "blockedId", source = "blockedUserId")
    UnblockUserCommand toCommand(UserUnblockedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "followerId", source = "followerUserId")
    @Mapping(target = "followedId", source = "followedUserId")
    CreateFollowNotificationCommand toCommand(UserFollowedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "removal", expression = "java(NotificationRemoval.user(event.userId()))")
    RemoveNotificationsCommand toRemoveNotificationsCommand(UserDeletedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "removal",
            expression = "java(NotificationRemoval.betweenUsers(event.blockerUserId(), event.blockedUserId()))")
    RemoveNotificationsCommand toRemoveNotificationsCommand(UserBlockedEvent event);

    @Mapping(target = "eventId", source = "id")
    @Mapping(target = "removal",
            expression = "java(NotificationRemoval.follow(event.followerUserId(), event.followedUserId()))")
    RemoveNotificationsCommand toRemoveNotificationsCommand(UserUnfollowedEvent event);
}
