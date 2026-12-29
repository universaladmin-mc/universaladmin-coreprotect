package dev.universaladmin.coreprotect.rollback;

import static dev.universaladmin.coreprotect.MemoryLog.change;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.Change;
import dev.universaladmin.coreprotect.log.ChangeKind;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PreviewTest {

    private static final Selection SELECTION = new Selection(List.of("Griefer"), 1000, new Area("world", 0, 64, 0, 20));

    private static Preview preview(Operation operation, List<Change> rows, List<Change> others) {
        return Preview.of(operation, SELECTION, rows, others, 100, null, chunk -> chunk.x() == 0, 2000);
    }

    private static RollbackRecord rollback(long at, int entries, boolean partial) {
        return new RollbackRecord(1, Operation.ROLLBACK, SELECTION, "Nick", at, entries, 0, 0, partial);
    }

    private static Change undone(long time, ChangeKind kind, String what, int x) {
        return new Change(time, "Griefer", kind, what, 1, "world", x, 64, 0, true);
    }

    @Test
    void brokenBlocksComeBackAndPlacedOnesVanish() {
        Preview preview = preview(Operation.ROLLBACK, List.of(
                change(1503, "Griefer", ChangeKind.PLACED, "tnt", 0, 70, 0),
                change(1502, "Griefer", ChangeKind.BROKEN, "stone", 1, 64, 0),
                change(1501, "Griefer", ChangeKind.BROKEN, "stone", 17, 64, 0),
                change(1500, "Griefer", ChangeKind.BROKEN, "glass", 2, 64, 0)), List.of());

        assertEquals(4, preview.entries());
        assertEquals(4, preview.blocks());
        assertEquals(Map.of("stone", 2, "glass", 1), preview.appearing());
        assertEquals(List.of("stone", "glass"), List.copyOf(preview.appearing().keySet()), "the most first");
        assertEquals(Map.of("tnt", 1), preview.disappearing());
        assertEquals(2, preview.chunks());
        assertEquals(1, preview.unloadedChunks());
        assertEquals(1, preview.unloadedBlocks());
        assertEquals(64, preview.lowest());
        assertEquals(70, preview.highest());
    }

    @Test
    void aRestoreIsTheOtherWayRound() {
        List<Change> done = List.of(
                new Change(1503, "Griefer", ChangeKind.PLACED, "tnt", 1, "world", 0, 70, 0, true),
                new Change(1502, "Griefer", ChangeKind.BROKEN, "stone", 1, "world", 1, 64, 0, true),
                change(1501, "Griefer", ChangeKind.BROKEN, "dirt", 2, 64, 0));
        Preview preview = preview(Operation.RESTORE, done, List.of());

        assertEquals(3, preview.entries(), "the dirt vanishes too, though nobody has brought it back");
        assertEquals(1, preview.alreadyDone());
        assertEquals(Map.of("tnt", 1), preview.appearing());
        assertEquals(Map.of("stone", 1, "dirt", 1), preview.disappearing());
    }

    @Test
    void severalChangesOfOneBlockCountOnce() {
        // Broke the stone, put dirt there, broke it again: only the stone comes back.
        Preview replaced = preview(Operation.ROLLBACK, List.of(
                change(1503, "Griefer", ChangeKind.BROKEN, "dirt", 0, 64, 0),
                change(1502, "Griefer", ChangeKind.PLACED, "dirt", 0, 64, 0),
                change(1501, "Griefer", ChangeKind.BROKEN, "stone", 0, 64, 0)), List.of());
        assertEquals(3, replaced.entries());
        assertEquals(Map.of("stone", 1), replaced.appearing());
        assertEquals(0, replaced.disappearingBlocks());

        // Placed and broken again: nothing changes in the world, but there are entries to mark.
        Preview nothing = preview(Operation.ROLLBACK, List.of(
                change(1502, "Griefer", ChangeKind.BROKEN, "dirt", 0, 64, 0),
                change(1501, "Griefer", ChangeKind.PLACED, "dirt", 0, 64, 0)), List.of());
        assertEquals(2, nothing.entries());
        assertEquals(0, nothing.blocks());
        assertEquals(0, nothing.chunks());
    }

    @Test
    void whatOthersBuiltThereSinceIsCounted() {
        List<Change> mine = List.of(change(1501, "Griefer", ChangeKind.BROKEN, "stone", 0, 64, 0),
                change(1500, "Griefer", ChangeKind.BROKEN, "stone", 1, 64, 0));
        Preview preview = preview(Operation.ROLLBACK, mine, List.of(
                change(1600, "Helper", ChangeKind.PLACED, "bricks", 0, 64, 0),
                change(1599, "Helper", ChangeKind.PLACED, "bricks", 9, 64, 0),
                change(1400, "Helper", ChangeKind.PLACED, "stone", 1, 64, 0)));

        assertEquals(1, preview.changedByOthers(), "later and at the same place only");
        assertTrue(preview.costsOthers());
    }

    @Test
    void onlyWhatIsLostCounts() {
        List<Change> mine = List.of(change(1503, "Griefer", ChangeKind.PLACED, "tnt", 0, 64, 0),
                change(1502, "Griefer", ChangeKind.BROKEN, "stone", 1, 64, 0),
                change(1501, "Griefer", ChangeKind.PLACED, "dirt", 2, 64, 0));
        Preview preview = preview(Operation.ROLLBACK, mine, List.of(
                change(1603, "Helper", ChangeKind.BROKEN, "tnt", 0, 64, 0), // it is gone, and stays gone
                change(1602, "#water", ChangeKind.PLACED, "water", 1, 64, 0), // nobody's work
                change(1601, "Helper", ChangeKind.PLACED, "chest", 2, 64, 0)));

        assertEquals(1, preview.changedByOthers(), "the chest");
    }

    @Test
    void whatOthersBuiltOnSomethingRolledBackCounts() {
        List<Change> rows = List.of(change(1700, "Griefer", ChangeKind.BROKEN, "dirt", 5, 64, 0), undone(1500, ChangeKind.BROKEN, "stone", 1));
        Preview preview = preview(Operation.ROLLBACK, rows, List.of(change(1600, "Owner", ChangeKind.PLACED, "bricks", 1, 64, 0)));

        assertEquals(2, preview.entries());
        assertEquals(2, preview.blocks());
        assertEquals(1, preview.alreadyDone());
        assertEquals(1, preview.changedByOthers());
    }

    @Test
    void theWayBackDoesNotCostWhatIsGoneAlready() {
        List<Change> rows = List.of(undone(1500, ChangeKind.BROKEN, "stone", 1), undone(1499, ChangeKind.PLACED, "tnt", 2));
        List<Change> others = List.of(change(1900, "Owner", ChangeKind.PLACED, "chest", 2, 64, 0),
                change(1600, "Owner", ChangeKind.PLACED, "bricks", 1, 64, 0));
        assertEquals(1, Preview.of(Operation.RESTORE, SELECTION, rows, others, 100, rollback(1800, 2, false), chunk -> true, 2000)
                .changedByOthers(), "the bricks were lost to the rollback, the chest came later");
        assertEquals(2, Preview.of(Operation.RESTORE, SELECTION, rows, others, 100, rollback(1800, 2, true), chunk -> true, 2000)
                .changedByOthers(), "nobody knows how far that one got");
    }

    @Test
    void whereTooMuchHappenedToReadThereMayBeMore() {
        List<Change> mine = List.of(change(1500, "Griefer", ChangeKind.BROKEN, "stone", 1, 64, 0));
        List<Change> busy = List.of(change(1602, "Farmer", ChangeKind.BROKEN, "wheat", 7, 64, 0), change(1601, "Farmer", ChangeKind.BROKEN, "wheat", 8, 64, 0));
        Preview preview = Preview.of(Operation.ROLLBACK, SELECTION, mine, busy, 1, null, chunk -> true, 2000);
        assertEquals(0, preview.changedByOthers());
        assertTrue(preview.maybeMoreOthers());
        assertTrue(preview.costsOthers(), "it has to be confirmed as if there were some");
        assertFalse(Preview.of(Operation.ROLLBACK, SELECTION, mine, busy, 2, null, chunk -> true, 2000).maybeMoreOthers());

        // The last one read is older than all of it: nothing that matters is missing.
        List<Change> older = List.of(change(1602, "Farmer", ChangeKind.BROKEN, "wheat", 7, 64, 0), change(1499, "Farmer", ChangeKind.BROKEN, "wheat", 8, 64, 0));
        assertFalse(Preview.of(Operation.ROLLBACK, SELECTION, mine, older, 1, null, chunk -> true, 2000).maybeMoreOthers());
    }

    @Test
    void doneAlreadyIsNothingToDoUnlessItStoppedInTheMiddle() {
        List<Change> done = List.of(undone(1500, ChangeKind.BROKEN, "stone", 1));
        assertTrue(preview(Operation.ROLLBACK, done, List.of()).nothingToDo());
        assertFalse(preview(Operation.RESTORE, done, List.of()).nothingToDo());
        List<Change> unmarked = List.of(change(1500, "Griefer", ChangeKind.BROKEN, "stone", 1, 64, 0));
        assertTrue(Preview.of(Operation.RESTORE, SELECTION, unmarked, List.of(), 100, rollback(1800, 1, false), chunk -> true, 2000).nothingToDo());
        assertFalse(Preview.of(Operation.RESTORE, SELECTION, unmarked, List.of(), 100, rollback(1800, 1, true), chunk -> true, 2000).nothingToDo());
    }

    @Test
    void aRestoreSaysWhenItBringsBackMoreThanItsRollbackDid() {
        List<Change> done = List.of(
                new Change(1502, "Griefer", ChangeKind.BROKEN, "stone", 1, "world", 1, 64, 0, true),
                new Change(1501, "Griefer", ChangeKind.BROKEN, "stone", 1, "world", 2, 64, 0, true));
        assertEquals(1, Preview.of(Operation.RESTORE, SELECTION, done, List.of(), 100, rollback(1800, 1, false), chunk -> true, 2000).doneByOthers());
        assertEquals(0, Preview.of(Operation.RESTORE, SELECTION, done, List.of(), 100, rollback(1800, 2, false), chunk -> true, 2000).doneByOthers());
        assertEquals(0, Preview.of(Operation.RESTORE, SELECTION, done, List.of(), 100, null, chunk -> true, 2000).doneByOthers());
    }

    @Test
    void tooManyAndNothing() {
        List<Change> rows = List.of(change(1502, "Griefer", ChangeKind.BROKEN, "stone", 1, 64, 0),
                change(1501, "Griefer", ChangeKind.BROKEN, "stone", 2, 64, 0));
        assertTrue(Preview.of(Operation.ROLLBACK, SELECTION, rows, List.of(), 1, null, chunk -> true, 2000).tooMany());
        assertFalse(Preview.of(Operation.ROLLBACK, SELECTION, rows, List.of(), 2, null, chunk -> true, 2000).tooMany());
        Preview nothing = preview(Operation.ROLLBACK, List.of(), List.of());
        assertTrue(nothing.empty());
        assertEquals(0, nothing.lowest());
    }
}
