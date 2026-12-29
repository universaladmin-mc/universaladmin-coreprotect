package dev.universaladmin.coreprotect.rollback;

/**
 * A rollback or restore that was done, or stopped in the middle.
 *
 * @param id       counts up from 1 on this server
 * @param by       the staff member
 * @param at       when it began, in seconds since 1970
 * @param entries  how many entries of the log it was about
 * @param wayBack  the one it took back, 0 if it was no way back
 * @param undoneBy the one that took it back, 0 as long as it stands
 * @param partial  whether it stopped in the middle: some blocks are changed, others are not, and the log may know neither
 */
public record RollbackRecord(int id, Operation operation, Selection selection, String by, long at, int entries, int wayBack, int undoneBy,
        boolean partial) {

    public boolean undone() {
        return undoneBy != 0;
    }

    RollbackRecord undoneBy(int other) {
        return new RollbackRecord(id, operation, selection, by, at, entries, wayBack, other, partial);
    }

    RollbackRecord finished(int changed) {
        return new RollbackRecord(id, operation, selection, by, at, changed, wayBack, undoneBy, false);
    }
}
