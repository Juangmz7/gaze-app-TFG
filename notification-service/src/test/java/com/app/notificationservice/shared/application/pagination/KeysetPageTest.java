package com.app.notificationservice.shared.application.pagination;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.app.notificationservice.shared.domain.model.pagination.KeysetPosition;
import com.app.notificationservice.shared.domain.model.pagination.PageLimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KeysetPageTest {

    private static final Instant BASE = Instant.parse("2026-12-01T10:00:00Z");

    @Test
    void shouldReturnEveryRowAndNoNextPositionWhenTheLookaheadRowIsMissing() {
        var rows = rows(3);

        var page = KeysetPage.fromLookahead(rows, new PageLimit(3), Row::position);

        assertThat(page.items()).isEqualTo(rows);
        assertThat(page.nextPosition()).isNull();
        assertThat(page.hasNext()).isFalse();
    }

    @Test
    void shouldDropTheLookaheadRowAndPointAtTheLastReturnedOne() {
        var rows = rows(4);

        var page = KeysetPage.fromLookahead(rows, new PageLimit(3), Row::position);

        assertThat(page.items()).containsExactlyElementsOf(rows.subList(0, 3));
        assertThat(page.nextPosition()).isEqualTo(rows.get(2).position());
        assertThat(page.hasNext()).isTrue();
    }

    @Test
    void shouldRejectMoreRowsThanTheLookaheadSize() {
        assertThatThrownBy(() -> KeysetPage.fromLookahead(rows(5), new PageLimit(3), Row::position))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldMapTheItemsAndKeepTheNextPosition() {
        var page = KeysetPage.fromLookahead(rows(4), new PageLimit(3), Row::position);

        var mapped = page.map(Row::id);

        assertThat(mapped.items()).containsExactlyElementsOf(page.items().stream().map(Row::id).toList());
        assertThat(mapped.nextPosition()).isEqualTo(page.nextPosition());
    }

    @Test
    void shouldRejectNullArguments() {
        assertThatThrownBy(() -> KeysetPage.fromLookahead(null, new PageLimit(3), Row::position))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> KeysetPage.fromLookahead(rows(1), null, Row::position))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> KeysetPage.<Row>fromLookahead(rows(1), new PageLimit(3), null))
                .isInstanceOf(NullPointerException.class);
    }

    private static List<Row> rows(int count) {
        return IntStream.range(0, count)
                .mapToObj(index -> new Row(UUID.randomUUID(), BASE.minusSeconds(index)))
                .toList();
    }

    private record Row(UUID id, Instant sortedAt) {

        KeysetPosition position() {
            return new KeysetPosition(sortedAt, id);
        }
    }
}
