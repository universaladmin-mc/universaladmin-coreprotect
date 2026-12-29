package dev.universaladmin.coreprotect.log;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Reads a {@link Query} step by step, newest first. The log keeps blocks,
 * containers and kills apart, and each can only be asked for a number of
 * entries: whatever is older than the last entry of a source that has more is
 * held back until the next step, so a list never has gaps in it.
 *
 * <p>One reader belongs to one list; its steps run one after the other on a
 * background thread.
 */
public final class ChangeReader {

    private static final Comparator<Change> NEWEST_FIRST = Comparator.comparingLong(Change::time).reversed();

    private final BlockLog log;
    private final Query query;
    private final int step;
    private final Map<ChangeSource, Position> open = new EnumMap<>(ChangeSource.class);
    private List<Change> heldBack = List.of();

    /** @param step how many entries of each source are read at once */
    public ChangeReader(BlockLog log, Query query, int step) {
        this.log = log;
        this.query = query;
        this.step = step;
        for (ChangeSource source : ChangeSource.values()) {
            if (query.wants(source)) {
                open.put(source, new Position(0, Long.MAX_VALUE));
            }
        }
    }

    /** Whether {@link #next} has more to give. */
    public boolean hasMore() {
        return !open.isEmpty() || !heldBack.isEmpty();
    }

    /**
     * The next entries, newest first - none only if there are no more.
     *
     * @param cancelled asked between two questions to the database: nobody waits for the answer any more
     */
    public List<Change> next(BooleanSupplier cancelled) throws BlockLogException {
        List<Change> ready = List.of();
        while (ready.isEmpty() && hasMore() && !cancelled.getAsBoolean()) {
            ready = read(cancelled);
        }
        return ready;
    }

    private List<Change> read(BooleanSupplier cancelled) throws BlockLogException {
        List<Change> found = new ArrayList<>(heldBack);
        long complete = Long.MIN_VALUE;
        for (ChangeSource source : List.copyOf(open.keySet())) {
            if (cancelled.getAsBoolean()) {
                return List.of();
            }
            Position position = open.get(source);
            List<Change> read = log.find(query, source, position.offset(), step);
            for (Change change : read) {
                // What happened since the last step moves everything along: these were read before.
                if (change.time() <= position.last()) {
                    found.add(change);
                }
            }
            if (read.size() < step) {
                open.remove(source);
            } else {
                long last = read.getLast().time();
                open.put(source, new Position(position.offset() + read.size(), last));
                complete = Math.max(complete, last);
            }
        }
        found.sort(NEWEST_FIRST);
        long from = complete;
        List<Change> ready = found.stream().filter(change -> change.time() >= from).toList();
        heldBack = List.copyOf(found.subList(ready.size(), found.size()));
        return ready;
    }

    private record Position(int offset, long last) {
    }
}
