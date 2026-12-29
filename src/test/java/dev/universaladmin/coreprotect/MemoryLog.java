package dev.universaladmin.coreprotect;

import dev.universaladmin.coreprotect.log.BlockLog;
import dev.universaladmin.coreprotect.log.BlockLogException;
import dev.universaladmin.coreprotect.log.Change;
import dev.universaladmin.coreprotect.log.ChangeKind;
import dev.universaladmin.coreprotect.log.ChangeSource;
import dev.universaladmin.coreprotect.log.LogState;
import dev.universaladmin.coreprotect.log.Query;
import dev.universaladmin.coreprotect.rollback.Content;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.coreprotect.rollback.Place;
import dev.universaladmin.coreprotect.rollback.Selection;
import dev.universaladmin.coreprotect.rollback.Site;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** A block log in memory that behaves like the real one, as far as this extension relies on it. */
public final class MemoryLog implements BlockLog {

    public static final String WORLD = "world";

    private final List<Change> entries = new ArrayList<>();
    public volatile LogState state = LogState.READY;
    /** How a rollback ends, {@code null} for a good end. */
    public volatile Applied applied;
    /** Runs while a rollback changes the world. */
    public volatile Runnable whileApplying = () -> { };
    public volatile int questions;
    /** How many of the next questions get no answer, as if the database was busy. */
    public volatile int silent;
    /** What has something in it. */
    public volatile Map<Place, String> filled = Map.of();

    /** Some that can have something in them, as the real world has it. */
    public static final Map<String, Content.Keeping> HOLDERS = Map.of("chest", Content.Keeping.STAYS, "barrel", Content.Keeping.STAYS,
            "armor_stand", Content.Keeping.STAYS, "item_frame", Content.Keeping.GOES, "lectern", Content.Keeping.IF_SAME_STATE);

    public static Map<Place, Content> contents(Map<Place, String> filled) {
        return filled.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                entry -> new Content(entry.getValue(), HOLDERS.get(entry.getValue()), "", entry.getKey())));
    }

    public static Change change(long time, String who, ChangeKind kind, String what, int x, int y, int z) {
        return new Change(time, who, kind, what, 1, WORLD, x, y, z, false);
    }

    public synchronized MemoryLog with(Change... changes) {
        entries.addAll(List.of(changes));
        return this;
    }

    public synchronized List<Change> entries() {
        return List.copyOf(entries);
    }

    /** The world to it: everything is loaded. */
    public Site look(String world, Set<Place> places, Set<String> kinds) {
        return new Site(places.stream().map(Place::chunk).collect(Collectors.toSet()), contents(filled), Map.of(), HOLDERS);
    }

    @Override
    public LogState state() {
        return state;
    }

    @Override
    public String version() {
        return "25.0";
    }

    @Override
    public List<Change> find(Query query, ChangeSource source, int offset, int limit) throws BlockLogException {
        return ask(entry -> query.kinds().contains(entry.kind()) && entry.kind().source() == source && entry.time() >= query.since()
                && (query.names().isEmpty() || query.names().contains(entry.who()))
                && (query.area() == null || query.area().contains(entry)), offset, limit);
    }

    @Override
    public List<Change> blocksIn(Selection selection, int limit) throws BlockLogException {
        return ask(selected(selection), 0, limit);
    }

    private static Predicate<Change> selected(Selection selection) {
        return entry -> isBlock(entry) && selection.covers(entry) && (selection.everybody() || selection.names().contains(entry.who()));
    }

    @Override
    public List<Change> blocksByOthers(Selection selection, int limit) throws BlockLogException {
        return ask(entry -> isBlock(entry) && selection.covers(entry) && !selection.names().contains(entry.who()), 0, limit);
    }

    private static boolean isBlock(Change entry) {
        return entry.kind().source() == ChangeSource.BLOCKS;
    }

    private synchronized List<Change> ask(Predicate<Change> wanted, int offset, int limit) throws BlockLogException {
        questions++;
        if (silent > 0) {
            silent--;
            throw new BlockLogException(state);
        }
        if (state != LogState.READY) {
            throw new BlockLogException(state);
        }
        return entries.stream().filter(wanted).sorted(Comparator.comparingLong(Change::time).reversed()).skip(offset).limit(limit).toList();
    }

    @Override
    public Applied apply(Operation operation, Selection selection) throws BlockLogException {
        if (state != LogState.READY) {
            throw new BlockLogException(state);
        }
        whileApplying.run();
        if (applied == null) {
            synchronized (this) {
                Predicate<Change> selected = selected(selection);
                int changed = (int) entries.stream().filter(selected).count();
                entries.replaceAll(entry -> selected.test(entry)
                        ? new Change(entry.time(), entry.who(), entry.kind(), entry.what(), entry.amount(), entry.world(),
                                entry.x(), entry.y(), entry.z(), operation == Operation.ROLLBACK, entry.state())
                        : entry);
                return Applied.done(changed);
            }
        }
        return applied;
    }
}
