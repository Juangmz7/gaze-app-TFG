package com.app.notificationservice.content.application.usecase;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.content.application.commands.DeleteCollabCommand;
import com.app.notificationservice.content.application.commands.SyncCollabCommand;
import com.app.notificationservice.content.application.repository.CollabReadModelRepository;
import com.app.notificationservice.content.domain.model.CollabSnapshot;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SyncCollabReadModelUseCaseTest {

    private static final UUID COLLAB_ID = UUID.randomUUID();
    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private CollabReadModelRepository collabReadModelRepository;

    @InjectMocks
    private SyncCollabReadModelUseCase useCase;

    @Test
    void shouldUpsertOwnerTitleAndStatus() {
        useCase.sync(new SyncCollabCommand(UUID.randomUUID(), UUID.randomUUID(), OCCURRED_AT, COLLAB_ID, OWNER_ID,
                "Band", "OPEN"));

        verify(collabReadModelRepository).upsert(new CollabSnapshot(COLLAB_ID, OWNER_ID, "Band", "OPEN", OCCURRED_AT));
    }

    @Test
    void shouldMarkADeletedCollab() {
        useCase.delete(new DeleteCollabCommand(UUID.randomUUID(), UUID.randomUUID(), OCCURRED_AT, COLLAB_ID));

        verify(collabReadModelRepository).markDeleted(COLLAB_ID, OCCURRED_AT);
    }
}
