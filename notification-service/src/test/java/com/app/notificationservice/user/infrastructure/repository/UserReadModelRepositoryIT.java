package com.app.notificationservice.user.infrastructure.repository;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;
import com.app.notificationservice.user.application.repository.BlockReadModelRepository;
import com.app.notificationservice.user.application.repository.UserReadModelRepository;
import com.app.notificationservice.user.domain.model.UserAccountStatus;
import com.app.notificationservice.user.domain.model.UserSnapshot;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class UserReadModelRepositoryIT {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID OTHER_USER_ID = UUID.randomUUID();
    private static final Instant T1 = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-01T11:00:00Z");

    @Autowired
    private UserReadModelRepository userReadModelRepository;
    @Autowired
    private BlockReadModelRepository blockReadModelRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TransactionTemplate transactionTemplate;

    private NotificationIntegrationSeeder seeder;

    @BeforeEach
    void setUp() {
        seeder = new NotificationIntegrationSeeder(jdbcTemplate);
        seeder.reset();
    }

    @Test
    void shouldApplyANewerUpdateAndIgnoreAnOlderOne() {
        var applied = inTransaction(() -> userReadModelRepository.update(
                new UserSnapshot(USER_ID, "new", "https://blob/new.jpg", "ACCEPTED", T2)));
        var stale = inTransaction(() -> userReadModelRepository.update(
                new UserSnapshot(USER_ID, "old", "https://blob/old.jpg", "BANNED", T1)));

        assertThat(applied).isTrue();
        assertThat(stale).isFalse();
        assertThat(seeder.row("users", "user_id", USER_ID))
                .containsEntry("username", "new")
                .containsEntry("picture_url", "https://blob/new.jpg")
                .containsEntry("account_status", "ACCEPTED");
    }

    @Test
    void shouldNotLetALateRegistrationOverwriteANewerUpdate() {
        inTransaction(() -> userReadModelRepository.update(
                new UserSnapshot(USER_ID, "renamed", "https://blob/a.jpg", "ACCEPTED", T2)));

        var applied = inTransaction(() -> userReadModelRepository.register(
                new UserSnapshot(USER_ID, "original", null, "ACCEPTED", T1)));

        assertThat(applied).isFalse();
        assertThat(seeder.row("users", "user_id", USER_ID))
                .containsEntry("username", "renamed")
                .containsEntry("picture_url", "https://blob/a.jpg");
    }

    @Test
    void shouldKeepTheStoredStatusWhenAnUpdateCarriesNone() {
        inTransaction(() -> userReadModelRepository.update(new UserSnapshot(USER_ID, "a", null, "BANNED", T1)));

        inTransaction(() -> userReadModelRepository.update(new UserSnapshot(USER_ID, "b", null, null, T2)));

        assertThat(inTransaction(() -> userReadModelRepository.findAccountStatus(USER_ID)))
                .contains(UserAccountStatus.BANNED);
    }

    @Test
    void shouldKeepADeletedUserDeletedEvenWhenANewerUpdateArrives() {
        inTransaction(() -> userReadModelRepository.register(new UserSnapshot(USER_ID, "a", null, "ACCEPTED", T1)));
        inTransaction(() -> {
            userReadModelRepository.markDeleted(USER_ID, T1.plusSeconds(1));
            return null;
        });

        var applied = inTransaction(() -> userReadModelRepository.update(
                new UserSnapshot(USER_ID, "back", null, "ACCEPTED", T2)));

        assertThat(applied).isFalse();
        assertThat(inTransaction(() -> userReadModelRepository.findAccountStatus(USER_ID)))
                .contains(UserAccountStatus.DELETED);
    }

    @Test
    void shouldStoreATombstoneForAUserDeletedBeforeBeingProjected() {
        inTransaction(() -> {
            userReadModelRepository.markDeleted(USER_ID, T1);
            return null;
        });

        assertThat(inTransaction(() -> userReadModelRepository.findAccountStatus(USER_ID)))
                .contains(UserAccountStatus.DELETED);
        assertThat(inTransaction(() -> userReadModelRepository.findAccountStatus(OTHER_USER_ID))).isEmpty();
    }

    @Test
    void shouldStoreABlockOnceAndSeeItFromBothSides() {
        var first = inTransaction(() -> blockReadModelRepository.insertIfAbsent(USER_ID, OTHER_USER_ID, T1));
        var second = inTransaction(() -> blockReadModelRepository.insertIfAbsent(USER_ID, OTHER_USER_ID, T2));

        assertThat(first).isTrue();
        assertThat(second).isFalse();
        assertThat(inTransaction(() -> blockReadModelRepository.existsBetween(USER_ID, OTHER_USER_ID))).isTrue();
        assertThat(inTransaction(() -> blockReadModelRepository.existsBetween(OTHER_USER_ID, USER_ID))).isTrue();
        assertThat(inTransaction(() -> blockReadModelRepository.existsBetween(USER_ID, UUID.randomUUID()))).isFalse();
    }

    @Test
    void shouldDeleteOnlyTheGivenDirectionOfABlock() {
        seeder.seedBlock(USER_ID, OTHER_USER_ID);
        seeder.seedBlock(OTHER_USER_ID, USER_ID);

        var deleted = inTransaction(() -> blockReadModelRepository.delete(USER_ID, OTHER_USER_ID));
        var deletedAgain = inTransaction(() -> blockReadModelRepository.delete(USER_ID, OTHER_USER_ID));

        assertThat(deleted).isTrue();
        assertThat(deletedAgain).isFalse();
        assertThat(inTransaction(() -> blockReadModelRepository.existsBetween(USER_ID, OTHER_USER_ID))).isTrue();
    }

    private <T> T inTransaction(Supplier<T> action) {
        return transactionTemplate.execute(status -> action.get());
    }
}
