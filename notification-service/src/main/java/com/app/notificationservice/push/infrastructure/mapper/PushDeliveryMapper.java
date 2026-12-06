package com.app.notificationservice.push.infrastructure.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import com.app.notificationservice.push.application.dto.PushDeliveryView;
import com.app.notificationservice.push.application.dto.PushGroupStatus;
import com.app.notificationservice.push.domain.model.PushDelivery;
import com.app.notificationservice.push.infrastructure.entity.PushDeliveryEntity;
import com.app.notificationservice.push.infrastructure.repository.PushDeliveryJpaRepository.PushDeliveryViewProjection;
import com.app.notificationservice.push.infrastructure.repository.PushDeliveryJpaRepository.PushGroupStatusProjection;

@Mapper(componentModel = "spring")
public interface PushDeliveryMapper {

    PushDelivery toDomain(PushDeliveryEntity entity);

    @Mapping(target = "actorCount", defaultValue = "0")
    @Mapping(target = "unreadCount", defaultValue = "0L")
    @Mapping(target = "deviceActive", defaultValue = "false")
    PushDeliveryView toView(PushDeliveryViewProjection projection);

    @Mapping(target = "deliveryInFlight", defaultValue = "false")
    PushGroupStatus toStatus(PushGroupStatusProjection projection);
}
