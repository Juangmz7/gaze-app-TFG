package com.app.notificationservice.content.application.usecase;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.content.application.commands.DeleteCommentCommand;
import com.app.notificationservice.content.application.commands.SyncCommentCommand;
import com.app.notificationservice.content.application.repository.CommentReadModelRepository;
import com.app.notificationservice.content.domain.model.CommentSnapshot;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SyncCommentReadModelUseCaseTest {

    private static final UUID COMMENT_ID = UUID.randomUUID();
    private static final UUID POST_ID = UUID.randomUUID();
    private static final UUID AUTHOR_ID = UUID.randomUUID();
    private static final UUID REPLY_TO = UUID.randomUUID();
    private static final Instant VERSION = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private CommentReadModelRepository commentReadModelRepository;

    @InjectMocks
    private SyncCommentReadModelUseCase useCase;

    @Test
    void shouldUpsertTheCommentWithAHundredCharacterPreview() {
        useCase.sync(new SyncCommentCommand(UUID.randomUUID(), UUID.randomUUID(), VERSION, COMMENT_ID, POST_ID,
                AUTHOR_ID, "x".repeat(150), REPLY_TO));

        verify(commentReadModelRepository).upsert(
                new CommentSnapshot(COMMENT_ID, POST_ID, AUTHOR_ID, REPLY_TO, "x".repeat(100), VERSION));
    }

    @Test
    void shouldMarkADeletedComment() {
        useCase.delete(new DeleteCommentCommand(UUID.randomUUID(), UUID.randomUUID(), VERSION, COMMENT_ID, POST_ID,
                AUTHOR_ID));

        verify(commentReadModelRepository).markDeleted(COMMENT_ID, POST_ID, AUTHOR_ID, VERSION);
    }
}
