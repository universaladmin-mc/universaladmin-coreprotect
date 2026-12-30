package dev.universaladmin.coreprotect.rollback;

import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.Change;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a rollback or restore would do, worked out from the log without
 * touching the world.
 *
 * @param entries         how many entries it changes
 * @param appearing       the blocks that come back, by kind, the most frequent first
 * @param disappearing    the blocks that vanish, by kind, the most frequent first
 * @param chunks          how many chunks it reaches into
 * @param unloadedChunks  how many of these nobody is near
 * @param unloadedBlocks  how many blocks are in them
 * @param alreadyDone     how many of the entries are marked as done already; they are done once more all the same
 * @param doneByOthers    for a restore: entries an earlier rollback had undone that is not the one to take back
 * @param losses          what is lost for good
 * @param unfinished      whether it takes back one that stopped in the middle - what is marked in the log says nothing then
 * @param people          how many different names are in it
 * @param tooMany         whether there are more entries than allowed - the rest of the numbers is incomplete then
 * @param lowest          the lowest block, 0 without any
 * @param highest         the highest block, 0 without any
 * @param madeAt          when it was worked out, in seconds since 1970
 */
public record Preview(
        Operation operation, Selection selection, int entries, Map<String, Integer> appearing, Map<String, Integer> disappearing,
        int chunks, int unloadedChunks, int unloadedBlocks, int alreadyDone, int doneByOthers, Losses losses,
        boolean unfinished, int people, boolean tooMany, int lowest, int highest, long madeAt) {

    /** A chunk of the world of the selection. */
    public record Chunk(int x, int z) {
    }

    public boolean empty() {
        return entries == 0;
    }

    /** Whether everything in it is as wanted already, as far as the log knows. */
    public boolean nothingToDo() {
        return empty() || alreadyDone == entries && !unfinished;
    }

    /**
     * What there is to say about it: the numbers are those of setting everything once more, but where all of it is as
     * wanted already, nobody can start that.
     */
    public Preview asShown() {
        if (tooMany || !nothingToDo()) {
            return this;
        }
        return new Preview(operation, selection, entries, Map.of(), Map.of(), 0, 0, 0, alreadyDone, doneByOthers,
                new Losses(Set.of(), false, Set.of(), Set.of()), unfinished, people, false, 0, 0, madeAt);
    }

    /** In how many places something other players did since would be lost. */
    public int changedByOthers() {
        return losses.changes().size();
    }

    /** Whether something other players did there since would be lost, or may be. */
    public boolean costsOthers() {
        return changedByOthers() > 0 || losses.maybeMore();
    }

    /** In how many places the contents of something would be lost. */
    public int contentsLost() {
        return losses.contents().size();
    }

    /** In how many more places that may be so, though nobody has looked. */
    public int contentsMaybeLost() {
        return losses.maybeContents().size();
    }

    /** Whether the contents of something would be lost, or may be. */
    public boolean costsContents() {
        return contentsLost() + contentsMaybeLost() > 0;
    }

    /** Whether something would be lost that no way back brings back: that needs a yes of its own. */
    public boolean losesSomething() {
        return costsOthers() || costsContents();
    }

    /** Whether it would do more than {@code shown} said: somebody went on meanwhile. */
    boolean goesFurtherThan(Preview shown) {
        return entries > shown.entries || losses.goFurtherThan(shown.losses);
    }

    /** How many blocks of the world it changes. */
    public int blocks() {
        return sum(appearing) + sum(disappearing);
    }

    public int appearingBlocks() {
        return sum(appearing);
    }

    public int disappearingBlocks() {
        return sum(disappearing);
    }

    private static int sum(Map<String, Integer> blocks) {
        return blocks.values().stream().mapToInt(Integer::intValue).sum();
    }

    /**
     * @param rows      the blocks of the selection, newest first
     * @param others    what others did there since, newest first; one more than {@code max} if there is more
     * @param max       how many entries are allowed
     * @param takesBack the one this is the way back from, {@code null} for none
     * @param site      what is there right now
     */
    public static Preview of(Operation operation, Selection selection, List<Change> rows, List<Change> others,
            int max, RollbackRecord takesBack, Site site, long madeAt) {
        int alreadyDone = 0;
        Set<String> people = new HashSet<>();
        // The newest entry of a block comes first: it says what was there in the end, the oldest what was there before.
        Map<Place, Change> newest = new HashMap<>();
        Map<Place, Change> oldest = new LinkedHashMap<>();
        for (Change row : rows) {
            if (row.rolledBack() == (operation == Operation.ROLLBACK)) {
                alreadyDone++;
            }
            people.add(row.who());
            Place place = Place.of(row);
            newest.putIfAbsent(place, row);
            oldest.put(place, row);
        }
        Map<String, Integer> appearing = new HashMap<>();
        Map<String, Integer> disappearing = new HashMap<>();
        Set<Chunk> chunks = new HashSet<>();
        Set<Chunk> unloaded = new HashSet<>();
        int unloadedBlocks = 0;
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        for (Place place : oldest.keySet()) {
            String before = Losses.before(oldest.get(place));
            String after = Losses.after(newest.get(place));
            String now = operation == Operation.ROLLBACK ? after : before;
            String then = operation == Operation.ROLLBACK ? before : after;
            if (now.equals(then)) {
                continue; // placed and broken again: nothing to see
            }
            if (then.isEmpty()) {
                disappearing.merge(now, 1, Integer::sum);
            } else {
                appearing.merge(then, 1, Integer::sum);
            }
            Chunk chunk = place.chunk();
            chunks.add(chunk);
            if (!site.loaded().contains(chunk)) {
                unloaded.add(chunk);
                unloadedBlocks++;
            }
            lowest = Math.min(lowest, place.y());
            highest = Math.max(highest, place.y());
        }
        boolean unfinished = takesBack != null && takesBack.partial();
        int undone = rows.size() - alreadyDone;
        int doneByOthers = operation == Operation.RESTORE && takesBack != null ? Math.max(0, undone - takesBack.entries()) : 0;
        boolean none = chunks.isEmpty();
        return new Preview(operation, selection, rows.size(), sorted(appearing), sorted(disappearing), chunks.size(), unloaded.size(),
                unloadedBlocks, alreadyDone, doneByOthers, Losses.of(operation, rows, others, max, takesBack, site), unfinished, people.size(),
                rows.size() > max, none ? 0 : lowest, none ? 0 : highest, madeAt);
    }

    private static Map<String, Integer> sorted(Map<String, Integer> blocks) {
        Map<String, Integer> sorted = new LinkedHashMap<>();
        blocks.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey()))
                .forEach(entry -> sorted.put(entry.getKey(), entry.getValue()));
        return sorted;
    }

    /** The middle of the area. */
    public Area area() {
        return selection.area();
    }
}
