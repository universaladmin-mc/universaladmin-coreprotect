package dev.universaladmin.coreprotect.rollback;

import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.Change;
import dev.universaladmin.coreprotect.log.LogNames;
import java.time.Duration;
import java.util.List;

/**
 * Which entries of the block log a rollback or restore is about. It names a
 * moment instead of "the last three hours", so the way back later means the
 * same entries.
 *
 * @param names whose changes, every name they are known by in the log; empty for everybody
 * @param since from when on, in seconds since 1970
 */
public record Selection(List<String> names, long since, Area area) {

    public Selection {
        names = LogNames.checked(names);
    }

    public boolean everybody() {
        return names.isEmpty();
    }

    /** Who it is about, for texts - {@code ""} for everybody. */
    public String who() {
        return names.isEmpty() ? "" : names.getFirst();
    }

    /** Whether it is about something that is not a player, such as {@code #tnt} - as far-reaching as everybody. */
    public boolean aboutNoPlayer() {
        return everybody() || names.stream().anyMatch(LogNames::isCause);
    }

    public Duration reach(long now) {
        return Duration.ofSeconds(Math.max(0, now - since));
    }

    public boolean covers(Change change) {
        return change.time() >= since && area.contains(change);
    }
}
