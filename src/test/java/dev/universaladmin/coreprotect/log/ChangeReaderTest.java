package dev.universaladmin.coreprotect.log;

import static dev.universaladmin.coreprotect.MemoryLog.change;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.coreprotect.MemoryLog;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class ChangeReaderTest {

    private static final Set<ChangeKind> ALL = EnumSet.allOf(ChangeKind.class);

    @Test
    void severalStepsGiveEverythingOnceAndInOrder() throws Exception {
        RandomGenerator random = RandomGenerator.of("L64X128MixRandom");
        MemoryLog log = new MemoryLog();
        ChangeKind[] kinds = ChangeKind.values();
        for (int i = 0; i < 2000; i++) {
            log.with(change(random.nextInt(100_000), "Griefer", kinds[Math.min(kinds.length - 1, random.nextInt(9))], "stone", i, 64, 0));
        }
        ChangeReader reader = new ChangeReader(log, new Query(List.of("Griefer"), 0, null, ALL), 100);

        List<Change> read = new ArrayList<>();
        while (reader.hasMore()) {
            read.addAll(reader.next(() -> false));
        }

        assertEquals(2000, read.size());
        assertEquals(2000, Set.copyOf(read).size());
        assertEquals(read.stream().sorted(Comparator.comparingLong(Change::time).reversed()).map(Change::time).toList(),
                read.stream().map(Change::time).toList());
    }

    @Test
    void whatHappensWhileReadingDoesNotShowEntriesTwice() throws Exception {
        MemoryLog log = new MemoryLog();
        for (int i = 0; i < 30; i++) {
            log.with(change(1000 + i, "Griefer", ChangeKind.BROKEN, "stone", i, 64, 0));
        }
        ChangeReader reader = new ChangeReader(log, new Query(List.of("Griefer"), 0, null, ALL), 10);
        List<Change> read = new ArrayList<>(reader.next(() -> false));
        for (int i = 0; i < 5; i++) {
            log.with(change(2000 + i, "Griefer", ChangeKind.BROKEN, "stone", 100 + i, 64, 0));
        }
        while (reader.hasMore()) {
            read.addAll(reader.next(() -> false));
        }

        assertTrue(read.stream().noneMatch(change -> change.time() >= 2000), "older entries only");
        // The one at the end of a step may come twice: the log knows no finer time than a second.
        assertTrue(read.size() <= 33, "read " + read.size());
        assertEquals(30, Set.copyOf(read).size());
    }

    @Test
    void onlyWhatWasAskedForIsRead() throws Exception {
        MemoryLog log = new MemoryLog().with(change(1000, "Griefer", ChangeKind.BROKEN, "stone", 0, 64, 0),
                change(1001, "Griefer", ChangeKind.OPENED, "chest", 0, 64, 0), change(900, "Griefer", ChangeKind.BROKEN, "stone", 0, 64, 0));
        ChangeReader reader = new ChangeReader(log, new Query(List.of("Griefer"), 950, null, ChangeKind.visible(false)), 100);

        assertEquals(List.of(1000L), reader.next(() -> false).stream().map(Change::time).toList());
        assertFalse(reader.hasMore());
        assertEquals(2, log.questions, "blocks and kills, not the containers");
    }

    @Test
    void nobodyWaitsAnyMore() throws Exception {
        MemoryLog log = new MemoryLog().with(change(1000, "Griefer", ChangeKind.BROKEN, "stone", 0, 64, 0));
        ChangeReader reader = new ChangeReader(log, new Query(List.of("Griefer"), 0, null, ALL), 10);

        assertEquals(List.of(), reader.next(() -> true));
        assertEquals(0, log.questions);
    }

    @Test
    void anAreaIsAskedForEverybodyButTheWholeServerIsNot() {
        new Query(List.of(), 0, new Area("world", 0, 64, 0, 5), ALL);
        assertThrows(IllegalArgumentException.class, () -> new Query(List.of(), 0, null, ALL));
    }

    @Test
    void aNameThatMeansEverybodyIsRefused() {
        for (String name : new String[] {"", " ", "#global", "#Global", "#container", "Nick,Other", " Nick"}) {
            assertFalse(LogNames.valid(name), name);
            assertThrows(IllegalArgumentException.class, () -> new Query(List.of(name), 0, null, ALL), name);
        }
        assertTrue(LogNames.valid("Nick_1") && LogNames.valid(".Bedrock Name") && LogNames.valid("#tnt"));
    }
}
