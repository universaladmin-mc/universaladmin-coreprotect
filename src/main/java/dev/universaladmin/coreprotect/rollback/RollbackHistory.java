package dev.universaladmin.coreprotect.rollback;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** The last rollbacks of this server, newest first, so that each can still be taken back after a restart. */
public final class RollbackHistory {

    static final int KEPT = 27;

    /** Where they are kept while the server is off. */
    public interface Store {
        List<RollbackRecord> load();

        /** Called on a background thread, one after the other. */
        void save(List<RollbackRecord> records);
    }

    private final Store store;
    private final List<RollbackRecord> records;
    private int lastId;

    public RollbackHistory(Store store) {
        this.store = store;
        this.records = new ArrayList<>(store.load());
        this.lastId = records.stream().mapToInt(RollbackRecord::id).max().orElse(0);
    }

    public synchronized List<RollbackRecord> all() {
        return List.copyOf(records);
    }

    public synchronized Optional<RollbackRecord> find(int id) {
        return records.stream().filter(entry -> entry.id() == id).findFirst();
    }

    /** The newest one that still stands. */
    public synchronized Optional<RollbackRecord> latest() {
        return records.stream().filter(entry -> !entry.undone()).findFirst();
    }

    /** Remembers a finished one and marks the one it took back. */
    synchronized RollbackRecord add(Operation operation, Selection selection, String by, long at, int entries, int wayBack) {
        RollbackRecord added = new RollbackRecord(++lastId, operation, selection, by, at, entries, wayBack, 0);
        records.replaceAll(entry -> entry.id() == wayBack ? entry.undoneBy(added.id()) : entry);
        records.addFirst(added);
        while (records.size() > KEPT) {
            records.removeLast();
        }
        store.save(List.copyOf(records));
        return added;
    }
}
