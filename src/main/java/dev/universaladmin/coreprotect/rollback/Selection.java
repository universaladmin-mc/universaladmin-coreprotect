package dev.universaladmin.coreprotect.rollback;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.Change;
import dev.universaladmin.coreprotect.log.LogNames;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

/**
 * Which entries of the block log a rollback or restore is about. It names a
 * moment instead of "the last three hours", so the way back later means the
 * same entries.
 *
 * @param names  whose changes, every name they are known by in the log; empty for everybody
 * @param since  from when on, in seconds since 1970
 * @param player who that is, by the name of their own; {@code null} if nobody knows or it is not a player
 */
public record Selection(List<String> names, long since, Area area, PlayerRef player) {

    public Selection {
        names = LogNames.checked(names);
    }

    /** Of names nobody knows a player for, or of everybody. */
    public Selection(List<String> names, long since, Area area) {
        this(names, since, area, null);
    }

    /**
     * The same if the player has another name by now: the log gives all their
     * entries the new one when they join this server with it.
     *
     * @param oldTaken whether somebody else has the old name; otherwise it stays, for entries that still have it
     */
    public Selection calledNow(String name, boolean oldTaken) {
        if (player == null || player.name().equals(name)) {
            return this;
        }
        List<String> now = names.stream().flatMap(old -> !old.equals(player.name()) ? Stream.of(old)
                : oldTaken ? Stream.of(name) : Stream.of(name, old)).toList();
        return new Selection(now, since, area, new PlayerRef(player.id(), name));
    }

    /** The same, one block further to each side. */
    Selection wider() {
        return new Selection(names, since, area.withRadius(area.radius() + 1), player);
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
