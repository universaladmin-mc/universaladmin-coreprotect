package dev.universaladmin.coreprotect.rollback;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The last rollbacks of this server, newest first, so that each can still be
 * taken back after a restart. One is written down before it changes anything:
 * if the server stops in the middle of it, it is known afterwards as
 * {@linkplain RollbackRecord#partial() partial}.
 */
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
    /** What changes the world right now, by number. */
    private final Map<Integer, RollbackRecord> begun = new LinkedHashMap<>();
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

    /** The one that was to take back {@code id}, stopped in the middle and still stands: it has to be taken back first. */
    public synchronized Optional<RollbackRecord> stoppedOver(int id) {
        return records.stream().filter(entry -> entry.wayBack() == id && entry.partial() && !entry.undone()).findFirst();
    }

    /** Those that change the world right now; {@link #all()} has them once they are over. */
    synchronized List<RollbackRecord> begun() {
        return List.copyOf(begun.values());
    }

    /** Writes down one that is about to change the world. */
    synchronized RollbackRecord begin(Operation operation, Selection selection, String by, long at, int entries, int wayBack) {
        RollbackRecord record = new RollbackRecord(++lastId, operation, selection, by, at, entries, wayBack, 0, true);
        begun.put(record.id(), record);
        save();
        return record;
    }

    /** It did not change anything after all. */
    synchronized void drop(RollbackRecord record) {
        begun.remove(record.id());
        save();
    }

    /** It is done; marks the one it took back. */
    synchronized RollbackRecord finish(RollbackRecord record, int entries) {
        records.replaceAll(entry -> entry.id() == record.wayBack() ? entry.undoneBy(record.id()) : entry);
        return over(record.finished(entries));
    }

    /** It stopped in the middle. The one it was to take back still stands: that can be tried again. */
    synchronized RollbackRecord stopped(RollbackRecord record) {
        return over(record);
    }

    private RollbackRecord over(RollbackRecord record) {
        begun.remove(record.id());
        records.addFirst(record);
        while (records.size() > KEPT) {
            records.removeLast();
        }
        save();
        return record;
    }

    private void save() {
        List<RollbackRecord> all = new ArrayList<>(begun.values());
        all.addAll(records);
        store.save(all);
    }
}
