package com.app.notificationservice.user.application.usecase;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.user.application.commands.BlockUserCommand;
import com.app.notificationservice.user.application.commands.UnblockUserCommand;
import com.app.notificationservice.user.application.repository.BlockReadModelRepository;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SyncBlockReadModelUseCaseTest {

    private static final UUID BLOCKER_ID = UUID.randomUUID();
    private static final UUID BLOCKED_ID = UUID.randomUUID();
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private BlockReadModelRepository blockReadModelRepository;

    @InjectMocks
    private SyncBlockReadModelUseCase useCase;

    @Test
    void shouldStoreTheBlockIdempotently() {
        useCase.block(new BlockUserCommand(UUID.randomUUID(), UUID.randomUUID(), OCCURRED_AT, BLOCKER_ID, BLOCKED_ID));

        verify(blockReadModelRepository).insertIfAbsent(BLOCKER_ID, BLOCKED_ID, OCCURRED_AT);
    }

    @Test
    void shouldRemoveTheBlock() {
        useCase.unblock(new UnblockUserCommand(UUID.randomUUID(), UUID.randomUUID(), OCCURRED_AT, BLOCKER_ID,
                BLOCKED_ID));

        verify(blockReadModelRepository).delete(BLOCKER_ID, BLOCKED_ID);
    }
}
