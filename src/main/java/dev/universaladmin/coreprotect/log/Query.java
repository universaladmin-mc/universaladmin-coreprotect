package dev.universaladmin.coreprotect.log;

import java.util.List;
import java.util.Set;

/**
 * What to look up.
 *
 * @param names whose changes, every name they are known by in the log; empty for everybody
 * @param since from when on, in seconds since 1970; 0 for everything there is
 * @param area  where, or {@code null} for everywhere - which only makes sense for somebody
 * @param kinds which changes
 */
public record Query(List<String> names, long since, Area area, Set<ChangeKind> kinds) {

    public Query {
        names = LogNames.checked(names);
        kinds = Set.copyOf(kinds);
        if (names.isEmpty() && area == null) {
            throw new IllegalArgumentException("Everybody everywhere is not a question the log can answer in time");
        }
    }

    boolean wants(ChangeSource source) {
        return kinds.stream().anyMatch(kind -> kind.source() == source);
    }
}
