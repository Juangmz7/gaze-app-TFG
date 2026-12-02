package com.app.notificationservice.content.application.usecase;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.content.application.commands.DeletePostCommand;
import com.app.notificationservice.content.application.commands.SyncPostCommand;
import com.app.notificationservice.content.application.repository.PostReadModelRepository;
import com.app.notificationservice.content.domain.model.PostMedia;
import com.app.notificationservice.content.domain.model.PostSnapshot;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SyncPostReadModelUseCaseTest {

    private static final UUID POST_ID = UUID.randomUUID();
    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private PostReadModelRepository postReadModelRepository;

    @InjectMocks
    private SyncPostReadModelUseCase useCase;

    @Test
    void shouldUpsertOwnerCaptionAndTheCoverOfTheFirstMedia() {
        useCase.sync(new SyncPostCommand(UUID.randomUUID(), UUID.randomUUID(), OCCURRED_AT, POST_ID, OWNER_ID,
                "Sunset", List.of(
                        new PostMedia("https://blob/2.jpg", "https://blob/2-thumb.jpg", "IMAGE", 1),
                        new PostMedia("https://blob/1.mp4", "https://blob/1-thumb.jpg", "VIDEO", 0))));

        verify(postReadModelRepository).upsert(
                new PostSnapshot(POST_ID, OWNER_ID, "Sunset", "https://blob/1-thumb.jpg", OCCURRED_AT));
    }

    @Test
    void shouldMarkADeletedPost() {
        useCase.delete(new DeletePostCommand(UUID.randomUUID(), UUID.randomUUID(), OCCURRED_AT, POST_ID, OWNER_ID));

        verify(postReadModelRepository).markDeleted(POST_ID, OWNER_ID, OCCURRED_AT);
    }
}
