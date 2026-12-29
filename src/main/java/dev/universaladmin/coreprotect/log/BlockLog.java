package dev.universaladmin.coreprotect.log;

import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.coreprotect.rollback.Selection;
import java.util.List;

/**
 * The block log behind this extension: CoreProtect, or something in memory
 * for the tests. Everything but {@link #state()} and {@link #version()} asks
 * a database and must never run on the server's main thread.
 */
public interface BlockLog {

    /** Whether it can be asked - cheap, from any thread. */
    LogState state();

    /** The version of the plugin that keeps the log, {@code ""} without one. */
    String version();

    /**
     * Entries of one source, newest first.
     *
     * @param offset how many of the newest to leave out
     * @param limit  how many at most; fewer mean that there are no more
     */
    List<Change> find(Query query, ChangeSource source, int offset, int limit) throws BlockLogException;

    /** The blocks a rollback or restore of {@code selection} looks at, newest first, at most {@code limit}. */
    List<Change> blocksIn(Selection selection, int limit) throws BlockLogException;

    /** What others than the people of {@code selection} did to blocks in its area since it begins, newest first. */
    List<Change> blocksByOthers(Selection selection, int limit) throws BlockLogException;

    /**
     * Rolls back or restores the blocks of {@code selection} and waits until
     * the world has changed. It goes by the entries alone: every one of them
     * is done, also those that are marked as rolled back (or restored) and
     * those somebody else has built over since.
     */
    Applied apply(Operation operation, Selection selection) throws BlockLogException;

    /**
     * How {@link #apply} ended.
     *
     * @param entries how many entries it was about, 0 unless it is done
     */
    record Applied(Outcome outcome, int entries) {

        public static final Applied NOT_STARTED = new Applied(Outcome.NOT_STARTED, 0);
        public static final Applied ABORTED = new Applied(Outcome.ABORTED, 0);

        public static Applied done(int entries) {
            return new Applied(Outcome.DONE, entries);
        }
    }

    enum Outcome {
        DONE,
        /** Nothing was changed: something else is using the log, e.g. a rollback somebody started with a command. */
        NOT_STARTED,
        /** It stopped on the way; some of the blocks may have changed. */
        ABORTED
    }
}
