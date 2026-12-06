package com.app.notificationservice.content.infrastructure.mapper;

import org.mapstruct.Mapper;

import com.app.notificationservice.content.domain.model.CollabReadModel;
import com.app.notificationservice.content.domain.model.CommentReadModel;
import com.app.notificationservice.content.domain.model.PostReadModel;
import com.app.notificationservice.content.infrastructure.entity.CollabReadModelEntity;
import com.app.notificationservice.content.infrastructure.entity.CommentReadModelEntity;
import com.app.notificationservice.content.infrastructure.entity.PostReadModelEntity;

@Mapper(componentModel = "spring")
public interface ContentReadModelMapper {

    PostReadModel toDomain(PostReadModelEntity entity);

    CommentReadModel toDomain(CommentReadModelEntity entity);

    CollabReadModel toDomain(CollabReadModelEntity entity);
}
