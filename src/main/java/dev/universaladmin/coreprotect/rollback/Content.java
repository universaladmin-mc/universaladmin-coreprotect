package dev.universaladmin.coreprotect.rollback;

/**
 * What is in, on or behind something right now: items in a chest, on an armor
 * stand or in a frame, water in a cauldron, bees in a hive.
 *
 * @param of      what it is in, by its name in the block log
 * @param keeping what becomes of it if the log sets the same thing once more
 * @param state   the state of the block it is in, {@code ""} if that does not matter
 * @param at      where to count it: both halves of a double chest name the same one
 */
public record Content(String of, Keeping keeping, String state, Place at) {

    /** What becomes of the content when the thing it is in stays and is only set once more. */
    public enum Keeping {
        /** It has nothing to do with the state of the block. */
        STAYS,
        /** It shows in the state of the block, which is set back to what the log says. */
        IF_SAME_STATE,
        /** The thing is replaced by a new one. */
        GOES
    }
}
