package dev.universaladmin.coreprotect.log;

/**
 * One entry of the block log.
 *
 * @param time       when, in seconds since 1970 - the log knows nothing finer
 * @param who        the name in the log; {@code #tnt}, {@code #fire}, ... if it was not a player
 * @param what       the block, item or creature in lower case, e.g. {@code stone}
 * @param amount     how many - 1 for a block
 * @param rolledBack whether a rollback has undone it
 * @param state      the state of the block, e.g. {@code minecraft:lectern[facing=north,...]}, where a rollback has to know it; otherwise {@code ""}
 */
public record Change(long time, String who, ChangeKind kind, String what, int amount, String world, int x, int y, int z,
        boolean rolledBack, String state) {

    /** One whose state does not matter. */
    public Change(long time, String who, ChangeKind kind, String what, int amount, String world, int x, int y, int z, boolean rolledBack) {
        this(time, who, kind, what, amount, world, x, y, z, rolledBack, "");
    }
}
