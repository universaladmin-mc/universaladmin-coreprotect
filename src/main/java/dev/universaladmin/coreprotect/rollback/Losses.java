package dev.universaladmin.coreprotect.rollback;

import dev.universaladmin.coreprotect.log.Change;
import dev.universaladmin.coreprotect.log.ChangeKind;
import dev.universaladmin.coreprotect.log.LogNames;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What a rollback or restore would take away for good: no way back brings it
 * back. Rather too much is in here than too little.
 *
 * @param changes       places where something another player has built or removed since would be lost
 * @param maybeMore     whether there may be more of these, because so much happened there that not all of it was read
 * @param contents      places where something is in, on or behind something right now that would lose it, whoever put it there
 * @param maybeContents the same for places nobody has looked at, because their chunks are not loaded: there may be something
 */
public record Losses(Set<Place> changes, boolean maybeMore, Set<Place> contents, Set<Place> maybeContents) {

    /** Whether there is something in it that {@code shown} did not say. */
    boolean goFurtherThan(Losses shown) {
        return !shown.changes.containsAll(changes) || maybeMore && !shown.maybeMore
                || !Stream.concat(contents.stream(), maybeContents.stream())
                        .allMatch(place -> shown.contents.contains(place) || shown.maybeContents.contains(place));
    }

    /** All places {@code rows} are about, to look at. */
    static Set<Place> places(Operation operation, List<Change> rows) {
        return touched(operation, rows).map(Place::of).collect(Collectors.toSet());
    }

    /** {@code rows}, and the other halves of what they bring back. What vanishes only takes a half of its own along. */
    private static Stream<Change> touched(Operation operation, List<Change> rows) {
        ChangeKind back = operation == Operation.ROLLBACK ? ChangeKind.BROKEN : ChangeKind.PLACED;
        return rows.stream().flatMap(row -> row.kind() == back ? withOtherHalf(row) : Stream.of(row));
    }

    private static Stream<Change> withOtherHalf(Change row) {
        return Stream.concat(Stream.of(row), Place.otherHalf(row).stream().map(half -> new Change(row.time(), row.who(), row.kind(),
                row.what(), row.amount(), row.world(), half.x(), half.y(), half.z(), row.rolledBack())));
    }

    /** What the entries say about one place: {@code first} is the oldest of them, {@code last} the newest. */
    private record Story(Change first, Change last, boolean takenAway) {

        Story before(Change older, boolean takesAway) {
            return new Story(older, last, takenAway || takesAway);
        }
    }

    /** @see Preview#of */
    static Losses of(Operation operation, List<Change> rows, List<Change> others, int max, RollbackRecord takesBack, Site site) {
        boolean rollback = operation == Operation.ROLLBACK;
        // The entries are done one by one, and CoreProtect empties a container as soon as one of them takes it away.
        ChangeKind takesAway = rollback ? ChangeKind.PLACED : ChangeKind.BROKEN;
        Map<Place, Story> stories = new HashMap<>();
        touched(operation, rows).forEach(row -> stories.merge(Place.of(row), new Story(row, row, row.kind() == takesAway),
                (story, older) -> story.before(older.first(), older.takenAway())));

        // By place, the newest first. A block that comes back is in the way of anything in its spot.
        Map<Place, Change> theirs = new HashMap<>();
        Map<Place, Change> theirsInTheWay = new HashMap<>();
        others.stream().filter(other -> !other.rolledBack()).flatMap(Losses::withOtherHalf).forEach(other -> {
            theirs.putIfAbsent(Place.of(other), other);
            theirsInTheWay.putIfAbsent(Place.of(other).asBlock(), other);
        });

        boolean unfinished = takesBack != null && takesBack.partial();
        // A finished one has already overwritten whatever was there before it.
        long settled = takesBack == null || unfinished ? Long.MIN_VALUE : takesBack.at();
        Set<Place> changes = new HashSet<>();
        Set<Place> contents = new HashSet<>();
        Set<Place> maybeContents = new HashSet<>();
        long since = Long.MAX_VALUE; // the first moment from which on it matters what others did
        for (Map.Entry<Place, Story> entry : stories.entrySet()) {
            Place place = entry.getKey();
            Story story = entry.getValue();
            // A rollback goes back to before the first entry, over all that happened in between.
            Change decides = rollback ? story.first() : story.last();
            String then = rollback ? before(story.first()) : after(story.last());

            long mine = Math.max(decides.time(), settled);
            since = Math.min(since, mine);
            Change other = (place.layer() == Place.Layer.BLOCK ? theirsInTheWay : theirs).get(place);
            if (other != null && other.time() >= mine && !LogNames.isCause(other.who())
                    && (!then.isEmpty() || other.kind() == ChangeKind.PLACED)) { // otherwise nothing is there, before and after
                changes.add(place);
            }

            Change last = theirs.get(place);
            Collection<String> now = last != null && last.time() >= Math.max(story.last().time(), settled) ? List.of(after(last))
                    : unfinished ? List.of(before(story.first()), after(story.last()))
                    : List.of(story.last().rolledBack() ? before(story.first()) : after(story.last()));
            // CoreProtect does not know which side a frame hung on: whatever hangs in the same spot goes along, and so do stands.
            boolean allOfThem = place.layer() == Place.Layer.HANGING || place.layer() == Place.Layer.STAND && story.takenAway();
            if (site.loaded().contains(place.chunk())) {
                Content content = site.contents().get(place);
                if (allOfThem && site.entities().getOrDefault(place, 0) > (now.contains("") ? 0 : 1)) {
                    contents.add(place);
                } else if (content != null && (story.takenAway() || !content.of().equals(then) || content.keeping() == Content.Keeping.GOES
                        || content.keeping() == Content.Keeping.IF_SAME_STATE && !content.state().equals(decides.state()))) {
                    contents.add(content.at());
                }
            } else if (allOfThem || now.stream().anyMatch(kind -> site.holders().containsKey(kind)
                    && (story.takenAway() || !kind.equals(then) || site.holders().get(kind) != Content.Keeping.STAYS))) {
                maybeContents.add(place);
            }
        }
        return new Losses(changes, others.size() > max && others.getLast().time() >= since, contents, maybeContents);
    }

    /** What was there before {@code change} - {@code ""} for nothing. */
    static String before(Change change) {
        return change.kind() == ChangeKind.BROKEN ? change.what() : "";
    }

    /** What was there after {@code change} - {@code ""} for nothing. */
    static String after(Change change) {
        return change.kind() == ChangeKind.PLACED ? change.what() : "";
    }
}
