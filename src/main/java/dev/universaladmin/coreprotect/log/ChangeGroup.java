package dev.universaladmin.coreprotect.log;

/**
 * The same thing done several times within a minute at the same place, as one
 * line: "64x Stone broken".
 *
 * @param newest  the latest of them - where a click leads
 * @param first   when the earliest was, in seconds since 1970
 * @param amount  how many blocks, items or creatures
 * @param entries how many entries of the log
 * @param undone  how many of these a rollback has undone
 */
public record ChangeGroup(Change newest, long first, long amount, int entries, int undone) {

    static ChangeGroup of(Change change) {
        return new ChangeGroup(change, change.time(), change.amount(), 1, change.rolledBack() ? 1 : 0);
    }

    ChangeGroup with(Change older) {
        return new ChangeGroup(newest, older.time(), amount + older.amount(), entries + 1, undone + (older.rolledBack() ? 1 : 0));
    }
}
