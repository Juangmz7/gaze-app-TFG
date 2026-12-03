package com.app.notificationservice.user.application.usecase;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.user.application.commands.DeleteUserCommand;
import com.app.notificationservice.user.application.commands.RegisterUserCommand;
import com.app.notificationservice.user.application.commands.UpdateUserCommand;
import com.app.notificationservice.user.application.repository.UserReadModelRepository;
import com.app.notificationservice.user.domain.model.UserAccountStatus;
import com.app.notificationservice.user.domain.model.UserSnapshot;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SyncUserReadModelUseCaseTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private UserReadModelRepository userReadModelRepository;

    @InjectMocks
    private SyncUserReadModelUseCase useCase;

    @Test
    void shouldRegisterANewUserAsAcceptedWithoutPicture() {
        useCase.register(new RegisterUserCommand(UUID.randomUUID(), UUID.randomUUID(), OCCURRED_AT, USER_ID, "alice"));

        verify(userReadModelRepository).register(
                new UserSnapshot(USER_ID, "alice", null, UserAccountStatus.ACCEPTED.name(), OCCURRED_AT));
    }

    @Test
    void shouldUpdateUsernameBarePictureAndStatusAsOfTheEvent() {
        useCase.update(new UpdateUserCommand(UUID.randomUUID(), UUID.randomUUID(), OCCURRED_AT, USER_ID, "alice2",
                "https://blob/avatars/alice.jpg", "BANNED"));

        verify(userReadModelRepository).update(
                new UserSnapshot(USER_ID, "alice2", "https://blob/avatars/alice.jpg", "BANNED", OCCURRED_AT));
    }

    @Test
    void shouldMarkADeletedUser() {
        useCase.delete(new DeleteUserCommand(UUID.randomUUID(), UUID.randomUUID(), OCCURRED_AT, USER_ID));

        verify(userReadModelRepository).markDeleted(USER_ID, OCCURRED_AT);
    }
}
