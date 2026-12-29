package dev.universaladmin.coreprotect.log;

/** The block log did not answer. {@link #state()} says why; {@link LogState#READY} means that it gave no reason. */
public final class BlockLogException extends Exception {

    private final LogState state;

    public BlockLogException(LogState state) {
        super("The block log did not answer: " + state);
        this.state = state;
    }

    public LogState state() {
        return state;
    }
}
