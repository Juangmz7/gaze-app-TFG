package com.app.notificationservice.notification.domain.model.valueobj;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.app.notificationservice.notification.domain.exception.InvalidNotificationIdsException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationIdsTest {

    @Test
    void shouldKeepTheIdsInTheOrderTheClientSentThem() {
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();

        var ids = NotificationIds.parse(List.of(first.toString(), second.toString()));

        assertThat(ids.values()).containsExactly(new NotificationGroupId(first), new NotificationGroupId(second));
    }

    @Test
    void shouldCollapseDuplicatesWhateverTheirCase() {
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();

        var ids = NotificationIds.parse(List.of(first.toString(), second.toString(),
                first.toString().toUpperCase(Locale.ROOT), first.toString()));

        assertThat(ids.values()).containsExactly(new NotificationGroupId(first), new NotificationGroupId(second));
    }

    @Test
    void shouldAcceptOneHundredEntriesEvenWhenTheyAreAllTheSameId() {
        var hundred = randomIds(NotificationIds.MAX_SIZE);
        var sameId = Collections.nCopies(NotificationIds.MAX_SIZE, UUID.randomUUID().toString());

        assertThat(NotificationIds.parse(hundred).values()).hasSize(NotificationIds.MAX_SIZE);
        assertThat(NotificationIds.parse(sameId).values()).hasSize(1);
    }

    @Test
    void shouldRejectAMissingOrEmptyList() {
        assertThatThrownBy(() -> NotificationIds.parse(null)).isInstanceOf(InvalidNotificationIdsException.class);
        assertThatThrownBy(() -> NotificationIds.parse(List.of()))
                .isInstanceOf(InvalidNotificationIdsException.class);
    }

    @Test
    void shouldRejectMoreThanOneHundredEntriesCountedBeforeCollapsingDuplicates() {
        var tooMany = randomIds(NotificationIds.MAX_SIZE + 1);
        var tooManyDuplicates = Collections.nCopies(NotificationIds.MAX_SIZE + 1, UUID.randomUUID().toString());

        assertThatThrownBy(() -> NotificationIds.parse(tooMany)).isInstanceOf(InvalidNotificationIdsException.class);
        assertThatThrownBy(() -> NotificationIds.parse(tooManyDuplicates))
                .isInstanceOf(InvalidNotificationIdsException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", " ", "not-a-uuid", "1-1-1-1-1", "123e4567e89b12d3a456426614174000",
            "123e4567-e89b-12d3-a456-42661417400", "123e4567-e89b-12d3-a456-4266141740000",
            "123e4567-e89b-12d3-a456-42661417400g", " 123e4567-e89b-12d3-a456-426614174000",
            "{123e4567-e89b-12d3-a456-426614174000}", "urn:uuid:123e4567-e89b-12d3-a456-426614174000"
    })
    void shouldRejectAMalformedId(String malformed) {
        var rawIds = List.of(UUID.randomUUID().toString(), malformed);

        assertThatThrownBy(() -> NotificationIds.parse(rawIds)).isInstanceOf(InvalidNotificationIdsException.class);
    }

    @Test
    void shouldRejectANullEntry() {
        var rawIds = Arrays.asList(UUID.randomUUID().toString(), null);

        assertThatThrownBy(() -> NotificationIds.parse(rawIds)).isInstanceOf(InvalidNotificationIdsException.class);
    }

    @Test
    void shouldGuardTheConstructorAndNotShareTheCallersSet() {
        var tooMany = new LinkedHashSet<NotificationGroupId>();
        IntStream.rangeClosed(0, NotificationIds.MAX_SIZE).forEach(index ->
                tooMany.add(new NotificationGroupId(UUID.randomUUID())));
        var withNull = new LinkedHashSet<NotificationGroupId>();
        withNull.add(null);
        var mutable = new LinkedHashSet<>(Set.of(new NotificationGroupId(UUID.randomUUID())));

        var ids = new NotificationIds(mutable);
        mutable.add(new NotificationGroupId(UUID.randomUUID()));

        assertThatThrownBy(() -> new NotificationIds(null)).isInstanceOf(InvalidNotificationIdsException.class);
        assertThatThrownBy(() -> new NotificationIds(Set.of())).isInstanceOf(InvalidNotificationIdsException.class);
        assertThatThrownBy(() -> new NotificationIds(tooMany)).isInstanceOf(InvalidNotificationIdsException.class);
        assertThatThrownBy(() -> new NotificationIds(withNull)).isInstanceOf(InvalidNotificationIdsException.class);
        assertThat(ids.values()).hasSize(1);
        assertThatThrownBy(() -> ids.values().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    private static List<String> randomIds(int count) {
        var ids = new ArrayList<String>();
        for (var index = 0; index < count; index++) {
            ids.add(UUID.randomUUID().toString());
        }
        return ids;
    }
}
