package dev.universaladmin.coreprotect.rollback;

/**
 * A rollback or restore that was done.
 *
 * @param id       counts up from 1 on this server
 * @param by       the staff member
 * @param at       when it was done, in seconds since 1970
 * @param entries  how many entries of the log it changed
 * @param wayBack  the one it took back, 0 if it was no way back
 * @param undoneBy the one that took it back, 0 as long as it stands
 */
public record RollbackRecord(int id, Operation operation, Selection selection, String by, long at, int entries, int wayBack, int undoneBy) {

    public boolean undone() {
        return undoneBy != 0;
    }

    RollbackRecord undoneBy(int other) {
        return new RollbackRecord(id, operation, selection, by, at, entries, wayBack, other);
    }
}
