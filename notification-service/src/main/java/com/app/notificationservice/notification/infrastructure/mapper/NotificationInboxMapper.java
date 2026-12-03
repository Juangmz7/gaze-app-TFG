package com.app.notificationservice.notification.infrastructure.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import com.app.notificationservice.notification.application.dto.NotificationView;
import com.app.notificationservice.notification.infrastructure.repository.NotificationGroupJpaRepository.NotificationInboxItemProjection;

@Mapper(componentModel = "spring")
public interface NotificationInboxMapper {

    @Mapping(target = "actorCount", defaultValue = "0")
    NotificationView toView(NotificationInboxItemProjection projection);
}
