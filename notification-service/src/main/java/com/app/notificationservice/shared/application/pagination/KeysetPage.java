package com.app.notificationservice.shared.application.pagination;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import com.app.notificationservice.shared.domain.model.pagination.KeysetPosition;
import com.app.notificationservice.shared.domain.model.pagination.PageLimit;

/**
 * One page of a keyset-paginated list. {@code nextPosition} is the sort key of the last item, or null on
 * the last page; the controller turns it into the opaque {@code nextCursor} (KeysetCursorCodec).
 */
public record KeysetPage<T>(List<T> items, KeysetPosition nextPosition) {

    public KeysetPage {
        Objects.requireNonNull(items, "items must not be null");
        items = List.copyOf(items);
    }

    /**
     * Builds the page from rows fetched with {@link PageLimit#lookaheadSize()}: the extra row only tells
     * that another page follows and is not returned.
     */
    public static <T> KeysetPage<T> fromLookahead(
            List<T> rows,
            PageLimit limit,
            Function<T, KeysetPosition> positionOf
    ) {
        Objects.requireNonNull(rows, "rows must not be null");
        Objects.requireNonNull(limit, "limit must not be null");
        Objects.requireNonNull(positionOf, "positionOf must not be null");
        if (rows.size() > limit.lookaheadSize()) {
            throw new IllegalArgumentException(String.format(
                    "rows must not exceed the lookahead size %d, got %d", limit.lookaheadSize(), rows.size()));
        }

        if (rows.size() <= limit.value()) {
            return new KeysetPage<>(rows, null);
        }
        var pageItems = rows.subList(0, limit.value());
        return new KeysetPage<>(pageItems, positionOf.apply(pageItems.getLast()));
    }

    public boolean hasNext() {
        return nextPosition != null;
    }

    public <R> KeysetPage<R> map(Function<T, R> mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        return new KeysetPage<>(items.stream().map(mapper).toList(), nextPosition);
    }
}
