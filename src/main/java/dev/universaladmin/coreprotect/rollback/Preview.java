package dev.universaladmin.coreprotect.rollback;

import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.Change;
import dev.universaladmin.coreprotect.log.ChangeKind;
import dev.universaladmin.coreprotect.log.LogNames;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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
 * @param changedByOthers places where something another player has built or removed since would be lost
 * @param maybeMoreOthers whether there may be more of these, because so much happened there that not all of it was read
 * @param emptied         containers with something in them right now that would lose it, whoever put it there
 * @param maybeEmptied    containers that would lose what is in them, if there is something: nobody looks into chunks that are not loaded
 * @param unfinished      whether it takes back one that stopped in the middle - what is marked in the log says nothing then
 * @param people          how many different names are in it
 * @param tooMany         whether there are more entries than allowed - the rest of the numbers is incomplete then
 * @param lowest          the lowest block, 0 without any
 * @param highest         the highest block, 0 without any
 * @param madeAt          when it was worked out, in seconds since 1970
 */
public record Preview(
        Operation operation, Selection selection, int entries, Map<String, Integer> appearing, Map<String, Integer> disappearing,
        int chunks, int unloadedChunks, int unloadedBlocks, int alreadyDone, int doneByOthers, int changedByOthers,
        boolean maybeMoreOthers, int emptied, int maybeEmptied, boolean unfinished, int people, boolean tooMany, int lowest, int highest, long madeAt) {

    /** A chunk of the world of the selection. */
    public record Chunk(int x, int z) {
    }

    /** A place in the world of the selection. */
    public record Block(int x, int y, int z) {

        static Block of(Change change) {
            return new Block(change.x(), change.y(), change.z());
        }

        public Chunk chunk() {
            return new Chunk(x >> 4, z >> 4);
        }
    }

    public boolean empty() {
        return entries == 0;
    }

    /** Whether everything in it is as wanted already, as far as the log knows. */
    public boolean nothingToDo() {
        return empty() || alreadyDone == entries && !unfinished;
    }

    /** Whether something other players did there since would be lost, or may be. */
    public boolean costsOthers() {
        return changedByOthers > 0 || maybeMoreOthers;
    }

    /** Whether something in containers would be lost, or may be. */
    public boolean emptiesContainers() {
        return emptied + maybeEmptied > 0;
    }

    /** Whether something would be lost that no way back brings back: that needs a yes of its own. */
    public boolean losesSomething() {
        return costsOthers() || emptiesContainers();
    }

    /** Whether it would do more than {@code shown} said: somebody went on meanwhile. */
    boolean goesFurtherThan(Preview shown) {
        return entries > shown.entries || changedByOthers > shown.changedByOthers || maybeMoreOthers && !shown.maybeMoreOthers
                || emptied + maybeEmptied > shown.emptied + shown.maybeEmptied;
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

    /** The places {@code rows} are about, to ask the server about. */
    static Set<Block> blocksOf(List<Change> rows) {
        return rows.stream().map(Block::of).collect(Collectors.toSet());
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
        Map<Block, Change> newest = new HashMap<>();
        Map<Block, Change> oldest = new LinkedHashMap<>();
        // CoreProtect does the entries one by one, and empties a container as soon as one of them takes the block away.
        Set<Block> takenAway = new HashSet<>();
        for (Change row : rows) {
            if (row.rolledBack() == (operation == Operation.ROLLBACK)) {
                alreadyDone++;
            }
            people.add(row.who());
            Block block = Block.of(row);
            newest.putIfAbsent(block, row);
            oldest.put(block, row);
            if (row.kind() == (operation == Operation.ROLLBACK ? ChangeKind.PLACED : ChangeKind.BROKEN)) {
                takenAway.add(block);
            }
        }
        Map<String, Integer> appearing = new HashMap<>();
        Map<String, Integer> disappearing = new HashMap<>();
        Set<Chunk> chunks = new HashSet<>();
        Set<Chunk> unloaded = new HashSet<>();
        int unloadedBlocks = 0;
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        for (Block block : oldest.keySet()) {
            String before = left(oldest.get(block), ChangeKind.BROKEN);
            String after = left(newest.get(block), ChangeKind.PLACED);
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
            Chunk chunk = block.chunk();
            chunks.add(chunk);
            if (!site.loaded().contains(chunk)) {
                unloaded.add(chunk);
                unloadedBlocks++;
            }
            lowest = Math.min(lowest, block.y());
            highest = Math.max(highest, block.y());
        }
        boolean unfinished = takesBack != null && takesBack.partial();
        // A finished one has already overwritten whatever was there before it.
        long settled = takesBack == null || unfinished ? Long.MIN_VALUE : takesBack.at();
        Map<Block, Change> last = new HashMap<>();
        others.stream().filter(other -> !other.rolledBack()).forEach(other -> last.putIfAbsent(Block.of(other), other));
        int overwritten = 0;
        int emptied = 0;
        int maybeEmptied = 0;
        long since = Long.MAX_VALUE; // the first moment from which on it matters what others did
        for (Block block : newest.keySet()) {
            String before = left(oldest.get(block), ChangeKind.BROKEN);
            String after = left(newest.get(block), ChangeKind.PLACED);
            String then = operation == Operation.ROLLBACK ? before : after;
            Change other = last.get(block);
            // A rollback goes back to before the first entry, over all that happened in between.
            long mine = Math.max((operation == Operation.ROLLBACK ? oldest : newest).get(block).time(), settled);
            since = Math.min(since, mine);
            if (other != null && other.time() >= mine && !LogNames.isCause(other.who())
                    && (!then.isEmpty() || other.kind() == ChangeKind.PLACED)) { // otherwise nothing is there, before and after
                overwritten++;
            }

            Predicate<String> loses = container -> takenAway.contains(block) || !container.equals(then);
            if (site.loaded().contains(block.chunk())) {
                String filled = site.filled().get(block);
                emptied += filled != null && loses.test(filled) ? 1 : 0;
                continue;
            }
            Stream<String> now;
            if (other != null && other.time() >= Math.max(newest.get(block).time(), settled)) {
                now = Stream.of(left(other, ChangeKind.PLACED));
            } else if (unfinished) {
                now = Stream.of(before, after);
            } else {
                now = Stream.of(newest.get(block).rolledBack() ? before : after);
            }
            maybeEmptied += now.anyMatch(kind -> site.containers().contains(kind) && loses.test(kind)) ? 1 : 0;
        }
        boolean maybeMore = others.size() > max && others.getLast().time() >= since;
        int undone = rows.size() - alreadyDone;
        int doneByOthers = operation == Operation.RESTORE && takesBack != null ? Math.max(0, undone - takesBack.entries()) : 0;
        boolean none = chunks.isEmpty();
        return new Preview(operation, selection, rows.size(), sorted(appearing), sorted(disappearing), chunks.size(), unloaded.size(),
                unloadedBlocks, alreadyDone, doneByOthers, overwritten, maybeMore, emptied, maybeEmptied, unfinished, people.size(), rows.size() > max,
                none ? 0 : lowest, none ? 0 : highest, madeAt);
    }

    /** What {@code change} left there, or found there - {@code ""} for nothing. */
    private static String left(Change change, ChangeKind something) {
        return change.kind() == something ? change.what() : "";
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
