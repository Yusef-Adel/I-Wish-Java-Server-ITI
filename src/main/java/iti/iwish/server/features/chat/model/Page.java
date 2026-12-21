package iti.iwish.server.features.chat.model;

import java.util.List;
import java.util.function.Function;

/** Contract list shape {"items":[...],"nextAfterId":null}; nextAfterId only when more rows exist. */
public record Page<T>(List<T> items, String nextAfterId) {

    /** Build from a query that fetched limit + 1 rows to learn whether another page exists. */
    public static <T> Page<T> of(List<T> rows, int limit, Function<T, String> idOf) {
        boolean hasMore = rows.size() > limit;
        List<T> items = List.copyOf(rows.subList(0, Math.min(rows.size(), limit)));
        return new Page<>(items, hasMore ? idOf.apply(items.getLast()) : null);
    }
}
