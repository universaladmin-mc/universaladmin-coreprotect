package dev.universaladmin.coreprotect.rollback;

import static dev.universaladmin.coreprotect.MemoryLog.change;
import static dev.universaladmin.coreprotect.MemoryLog.contents;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.coreprotect.MemoryLog;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.Change;
import dev.universaladmin.coreprotect.log.ChangeKind;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PreviewTest {

    private static final Selection SELECTION = new Selection(List.of("Griefer"), 1000, new Area("world", 0, 64, 0, 20));

    private static final Map<String, Content.Keeping> HOLDERS = MemoryLog.HOLDERS;

    /** Everything is loaded, and there is nothing in it. */
    private static final Site ALL = new Site(Set.of(new Preview.Chunk(0, 0), new Preview.Chunk(1, 0)), Map.of(), Map.of(), HOLDERS);

    /** Only the chunk at 0 is loaded. */
    private static Site site(Map<Place, String> filled) {
        return new Site(Set.of(new Preview.Chunk(0, 0)), contents(filled), Map.of(), HOLDERS);
    }

    private static Place at(int x) {
        return new Place(x, 64, 0, Place.Layer.BLOCK);
    }

    private static Preview preview(Operation operation, List<Change> rows, List<Change> others) {
        return Preview.of(operation, SELECTION, rows, others, 100, null, site(Map.of()), 2000);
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
        assertEquals(1, Preview.of(Operation.RESTORE, SELECTION, rows, others, 100, rollback(1800, 2, false), ALL, 2000)
                .changedByOthers(), "the bricks were lost to the rollback, the chest came later");
        assertEquals(2, Preview.of(Operation.RESTORE, SELECTION, rows, others, 100, rollback(1800, 2, true), ALL, 2000)
                .changedByOthers(), "nobody knows how far that one got");
    }

    @Test
    void whatOthersDidInBetweenIsLostToo() {
        // Griefed, rolled back, renovated by the owner, griefed again: the rollback goes back to before all of it.
        List<Change> rows = List.of(change(1700, "Griefer", ChangeKind.BROKEN, "gold_block", 1, 64, 0), undone(1500, ChangeKind.BROKEN, "stone", 1));
        List<Change> others = List.of(change(1600, "Owner", ChangeKind.PLACED, "gold_block", 1, 64, 0));
        assertEquals(1, preview(Operation.ROLLBACK, rows, others).changedByOthers());
        assertEquals(0, preview(Operation.ROLLBACK, rows, List.of(change(1400, "Owner", ChangeKind.PLACED, "stone", 1, 64, 0))).changedByOthers());
        // A restore ends with the last thing the griefer did: what was there before that is gone in any case.
        assertEquals(0, preview(Operation.RESTORE, rows, others).changedByOthers());

        // Not everything was read, back to the first time.
        List<Change> busy = List.of(change(1650, "Farmer", ChangeKind.BROKEN, "wheat", 7, 64, 0), change(1640, "Farmer", ChangeKind.BROKEN, "wheat", 8, 64, 0));
        assertTrue(Preview.of(Operation.ROLLBACK, SELECTION, rows, busy, 1, null, ALL, 2000).losses().maybeMore());
        assertFalse(Preview.of(Operation.RESTORE, SELECTION, rows, busy, 1, null, ALL, 2000).losses().maybeMore());
    }

    /** What is in a container is not in the log of blocks, whoever put it there. */
    @Test
    void whatIsInAVanishingContainerIsLost() {
        List<Change> broken = List.of(undone(1500, ChangeKind.BROKEN, "chest", 1), undone(1499, ChangeKind.BROKEN, "stone", 2));
        Preview wayBack = Preview.of(Operation.RESTORE, SELECTION, broken, List.of(), 100, rollback(1800, 2, false), site(Map.of(at(1), "chest")), 2000);
        assertEquals(1, wayBack.contentsLost());
        assertEquals(0, wayBack.contentsMaybeLost());
        assertFalse(wayBack.costsOthers());
        assertTrue(wayBack.losesSomething());

        List<Change> placed = List.of(change(1501, "Griefer", ChangeKind.PLACED, "chest", 1, 64, 0),
                change(1500, "Griefer", ChangeKind.BROKEN, "stone", 1, 64, 0));
        assertEquals(1, Preview.of(Operation.ROLLBACK, SELECTION, placed, List.of(), 100, null, site(Map.of(at(1), "chest")), 2000).contentsLost(),
                "also when another block takes its place");
        Preview empty = preview(Operation.ROLLBACK, placed, List.of());
        assertFalse(empty.losesSomething(), "nothing is in it");
    }

    @Test
    void aContainerThatStaysKeepsWhatIsInIt() {
        List<Change> rows = List.of(change(1700, "Griefer", ChangeKind.BROKEN, "stone", 3, 64, 0), undone(1500, ChangeKind.BROKEN, "chest", 1));
        assertEquals(0, Preview.of(Operation.ROLLBACK, SELECTION, rows, List.of(), 100, null, site(Map.of(at(1), "chest")), 2000).contentsLost());
        assertEquals(1, Preview.of(Operation.ROLLBACK, SELECTION, rows, List.of(), 100, null, site(Map.of(at(1), "barrel")), 2000).contentsLost(),
                "somebody has put another one there");
    }

    /** CoreProtect goes through the entries one by one, and empties what is there as soon as one of them takes the block away. */
    @Test
    void aContainerThatVanishesOnTheWayIsEmptied() {
        Site filled = site(Map.of(at(1), "chest"));
        List<Change> again = List.of(change(1501, "Griefer", ChangeKind.PLACED, "chest", 1, 64, 0),
                change(1500, "Griefer", ChangeKind.BROKEN, "chest", 1, 64, 0));
        assertEquals(1, Preview.of(Operation.ROLLBACK, SELECTION, again, List.of(), 100, null, filled, 2000).contentsLost());
        assertEquals(1, Preview.of(Operation.RESTORE, SELECTION, again, List.of(), 100, null, filled, 2000).contentsLost());

        List<Change> dirt = List.of(change(1700, "Griefer", ChangeKind.BROKEN, "stone", 3, 64, 0),
                undone(1501, ChangeKind.PLACED, "dirt", 1), undone(1500, ChangeKind.BROKEN, "chest", 1));
        assertEquals(1, Preview.of(Operation.ROLLBACK, SELECTION, dirt, List.of(), 100, null, filled, 2000).contentsLost(),
                "the dirt that is long gone is taken away once more");
    }

    @Test
    void whereNobodyLooksAContainerMayHoldSomething() {
        int far = 17;
        List<Change> placed = List.of(change(1500, "Griefer", ChangeKind.PLACED, "chest", far, 64, 0));
        Preview preview = preview(Operation.ROLLBACK, placed, List.of());
        assertEquals(0, preview.contentsLost());
        assertEquals(1, preview.contentsMaybeLost());
        assertTrue(preview.losesSomething());

        assertEquals(1, preview(Operation.RESTORE, List.of(undone(1500, ChangeKind.BROKEN, "chest", far)), List.of()).contentsMaybeLost());
        assertEquals(0, preview(Operation.ROLLBACK, List.of(change(1500, "Griefer", ChangeKind.BROKEN, "chest", far, 64, 0)), List.of())
                .contentsMaybeLost(), "it is gone");
        assertEquals(0, preview(Operation.ROLLBACK, List.of(change(1500, "Griefer", ChangeKind.PLACED, "stone", far, 64, 0)), List.of())
                .contentsMaybeLost());
        List<Change> dirt = List.of(change(1501, "Griefer", ChangeKind.PLACED, "dirt", far, 64, 0), change(1500, "Griefer", ChangeKind.BROKEN, "chest", far, 64, 0));
        assertEquals(0, preview(Operation.ROLLBACK, dirt, List.of()).contentsMaybeLost(), "there is dirt");
        assertEquals(1, preview(Operation.ROLLBACK, dirt, List.of(change(1600, "Owner", ChangeKind.PLACED, "chest", far, 64, 0))).contentsMaybeLost(),
                "the owner has put a new one there");
        List<Change> back = List.of(undone(1501, ChangeKind.PLACED, "dirt", far), undone(1500, ChangeKind.BROKEN, "chest", far));
        assertEquals(1, preview(Operation.ROLLBACK, back, List.of()).contentsMaybeLost(), "it was brought back, and is emptied on the way");
    }

    @Test
    void somethingPutIntoAContainerMeanwhileGoesFurther() {
        List<Change> placed = List.of(change(1500, "Griefer", ChangeKind.PLACED, "chest", 1, 64, 0), change(1499, "Griefer", ChangeKind.PLACED, "chest", 17, 64, 0));
        Preview shown = preview(Operation.ROLLBACK, placed, List.of());
        assertTrue(Preview.of(Operation.ROLLBACK, SELECTION, placed, List.of(), 100, null, site(Map.of(at(1), "chest")), 2000).goesFurtherThan(shown));
        // The far one is loaded by now, and there is something in it: that was said.
        Site loaded = new Site(ALL.loaded(), contents(Map.of(at(17), "chest")), Map.of(), HOLDERS);
        assertFalse(Preview.of(Operation.ROLLBACK, SELECTION, placed, List.of(), 100, null, loaded, 2000).goesFurtherThan(shown));
    }

    /** One emptied, another one filled: as many as before, but not the same. */
    @Test
    void somewhereElseGoesFurtherToo() {
        List<Change> placed = List.of(change(1501, "Griefer", ChangeKind.PLACED, "chest", 1, 64, 0),
                change(1500, "Griefer", ChangeKind.PLACED, "chest", 2, 64, 0));
        Preview shown = Preview.of(Operation.ROLLBACK, SELECTION, placed, List.of(), 100, null, site(Map.of(at(1), "chest")), 2000);
        assertTrue(Preview.of(Operation.ROLLBACK, SELECTION, placed, List.of(), 100, null, site(Map.of(at(2), "chest")),
                2000).goesFurtherThan(shown));
        assertFalse(shown.goesFurtherThan(shown));

        Preview others = preview(Operation.ROLLBACK, placed, List.of(change(1600, "Owner", ChangeKind.PLACED, "stone", 1, 64, 0)));
        assertTrue(preview(Operation.ROLLBACK, placed, List.of(change(1601, "Owner", ChangeKind.PLACED, "stone", 2, 64, 0))).goesFurtherThan(others));
    }

    private static int lost(Operation operation, List<Change> rows, Content content) {
        return Preview.of(operation, SELECTION, rows, List.of(), 100, null,
                new Site(ALL.loaded(), Map.of(content.at(), content), Map.of(), HOLDERS), 2000).contentsLost();
    }

    private static Change inState(ChangeKind kind, String what, String state) {
        return new Change(1500, "Griefer", kind, what, 1, "world", 1, 64, 0, true, state);
    }

    @Test
    void aFrameIsReplacedByAnEmptyOne() {
        Content frame = new Content("item_frame", Content.Keeping.GOES, "", new Place(1, 64, 0, Place.Layer.HANGING));
        assertEquals(1, lost(Operation.ROLLBACK, List.of(undone(1500, ChangeKind.BROKEN, "item_frame", 1)), frame), "set once more");
        assertEquals(1, lost(Operation.RESTORE, List.of(undone(1500, ChangeKind.BROKEN, "item_frame", 1)), frame), "taken away");
        assertEquals(0, lost(Operation.ROLLBACK, List.of(undone(1500, ChangeKind.BROKEN, "glass", 1)), frame), "it is not about the frame");
    }

    @Test
    void aStandKeepsWhatIsOnItIfItIsThereAlready() {
        Content stand = new Content("armor_stand", Content.Keeping.STAYS, "", new Place(1, 64, 0, Place.Layer.STAND));
        assertEquals(0, lost(Operation.ROLLBACK, List.of(undone(1500, ChangeKind.BROKEN, "armor_stand", 1)), stand));
        assertEquals(1, lost(Operation.RESTORE, List.of(undone(1500, ChangeKind.BROKEN, "armor_stand", 1)), stand));
        assertEquals(1, lost(Operation.ROLLBACK, List.of(change(1500, "Griefer", ChangeKind.PLACED, "armor_stand", 1, 64, 0)), stand));
        // On a carpet that has been taken away, too: the stand is not what stood there in the end.
        assertEquals(0,
                lost(Operation.ROLLBACK, List.of(undone(1501, ChangeKind.BROKEN, "armor_stand", 1), undone(1500, ChangeKind.BROKEN, "red_carpet", 1)), stand));
    }

    private static int lostOf(int there, Operation operation, Place.Layer layer, Change... rows) {
        return Preview.of(operation, SELECTION, List.of(rows), List.of(), 100, null,
                new Site(ALL.loaded(), Map.of(), Map.of(new Place(1, 64, 0, layer), there), HOLDERS), 2000).contentsLost();
    }

    /** CoreProtect does not know which side a frame hung on, and takes whatever hangs in the same spot along. */
    @Test
    void anotherOneInTheSameSpotGoesToo() {
        Place.Layer hanging = Place.Layer.HANGING;
        Change placed = change(1500, "Griefer", ChangeKind.PLACED, "item_frame", 1, 64, 0);
        Change broken = change(1500, "Griefer", ChangeKind.BROKEN, "item_frame", 1, 64, 0);
        assertEquals(0, lostOf(1, Operation.ROLLBACK, hanging, placed), "the griefer's own, with nothing in it");
        assertEquals(1, lostOf(2, Operation.ROLLBACK, hanging, placed));
        assertEquals(0, lostOf(0, Operation.ROLLBACK, hanging, broken));
        assertEquals(1, lostOf(1, Operation.ROLLBACK, hanging, broken), "it makes room for the one that comes back");

        Place.Layer stand = Place.Layer.STAND;
        assertEquals(0, lostOf(1, Operation.ROLLBACK, stand, change(1500, "Griefer", ChangeKind.PLACED, "armor_stand", 1, 64, 0)));
        assertEquals(1, lostOf(2, Operation.ROLLBACK, stand, change(1500, "Griefer", ChangeKind.PLACED, "armor_stand", 1, 64, 0)));
        assertEquals(0, lostOf(1, Operation.ROLLBACK, stand, change(1500, "Griefer", ChangeKind.BROKEN, "armor_stand", 1, 64, 0)), "it stays");

        // Where nobody looks, there may be another one.
        assertEquals(1,
                preview(Operation.ROLLBACK, List.of(change(1500, "Griefer", ChangeKind.BROKEN, "item_frame", 17, 64, 0)), List.of()).contentsMaybeLost());
        assertEquals(1, preview(Operation.ROLLBACK, List.of(change(1501, "Griefer", ChangeKind.BROKEN, "armor_stand", 17, 64, 0),
                change(1500, "Griefer", ChangeKind.PLACED, "armor_stand", 17, 64, 0)), List.of()).contentsMaybeLost());
        assertEquals(0,
                preview(Operation.ROLLBACK, List.of(change(1500, "Griefer", ChangeKind.BROKEN, "armor_stand", 17, 64, 0)), List.of()).contentsMaybeLost());
    }

    @Test
    void whatShowsInTheStateOfABlockIsSetBack() {
        String empty = "minecraft:lectern[facing=north,has_book=false,powered=false]";
        String full = "minecraft:lectern[facing=north,has_book=true,powered=false]";
        Content book = new Content("lectern", Content.Keeping.IF_SAME_STATE, full, at(1));
        assertEquals(1, lost(Operation.ROLLBACK, List.of(inState(ChangeKind.BROKEN, "lectern", empty)), book));
        assertEquals(0, lost(Operation.ROLLBACK, List.of(inState(ChangeKind.BROKEN, "lectern", full)), book), "CoreProtect does not touch it");
        assertEquals(1, lost(Operation.RESTORE, List.of(inState(ChangeKind.BROKEN, "lectern", full)), book));
        assertEquals(1, lost(Operation.ROLLBACK, List.of(inState(ChangeKind.BROKEN, "cauldron", "minecraft:cauldron")),
                new Content("water_cauldron", Content.Keeping.IF_SAME_STATE, "minecraft:water_cauldron[level=3]", at(1))), "it is another block");

        // Where nobody looks, it may have been filled since.
        assertEquals(1, preview(Operation.ROLLBACK, List.of(undone(1500, ChangeKind.BROKEN, "lectern", 17)), List.of()).contentsMaybeLost());
        assertEquals(1, preview(Operation.ROLLBACK, List.of(undone(1500, ChangeKind.BROKEN, "item_frame", 17)), List.of()).contentsMaybeLost());
        assertEquals(0, preview(Operation.ROLLBACK, List.of(undone(1500, ChangeKind.BROKEN, "armor_stand", 17)), List.of()).contentsMaybeLost());
    }

    @Test
    void aDoubleChestCountsOnce() {
        List<Change> placed = List.of(change(1501, "Griefer", ChangeKind.PLACED, "chest", 1, 64, 0),
                change(1500, "Griefer", ChangeKind.PLACED, "chest", 2, 64, 0));
        Content both = new Content("chest", Content.Keeping.STAYS, "", at(1));
        assertEquals(1, Preview.of(Operation.ROLLBACK, SELECTION, placed, List.of(), 100, null,
                new Site(ALL.loaded(), Map.of(at(1), both, at(2), both), Map.of(), HOLDERS), 2000).contentsLost());
    }

    private static Change half(ChangeKind kind, String what, String state) {
        return new Change(1500, "Griefer", kind, what, 1, "world", 1, 64, 0, false, state);
    }

    /** The log has one half of a door, a bed or a tall plant; the other one comes back with it, over what is there now. */
    @Test
    void theOtherHalfIsInTheWay() {
        Map<String, Place> halves = Map.of(
                "minecraft:oak_door[facing=west,half=lower,hinge=left,open=false,powered=false]", new Place(1, 65, 0, Place.Layer.BLOCK),
                "minecraft:pitcher_plant[half=upper]", new Place(1, 63, 0, Place.Layer.BLOCK),
                "minecraft:red_bed[facing=north,occupied=false,part=foot]", new Place(1, 64, -1, Place.Layer.BLOCK),
                "minecraft:red_bed[facing=south,occupied=false,part=foot]", new Place(1, 64, 1, Place.Layer.BLOCK),
                "minecraft:red_bed[facing=west,occupied=false,part=foot]", new Place(0, 64, 0, Place.Layer.BLOCK),
                "minecraft:red_bed[facing=east,occupied=false,part=foot]", new Place(2, 64, 0, Place.Layer.BLOCK));
        halves.forEach((state, there) -> {
            String what = state.substring("minecraft:".length(), state.indexOf('['));
            List<Change> broken = List.of(half(ChangeKind.BROKEN, what, state));
            assertTrue(Losses.places(Operation.ROLLBACK, broken).contains(there), state);
            Site full = new Site(Set.of(new Preview.Chunk(0, 0), new Preview.Chunk(0, -1)), contents(Map.of(there, "barrel")), Map.of(), HOLDERS);
            List<Change> others = List.of(change(1600, "Owner", ChangeKind.PLACED, "barrel", there.x(), there.y(), there.z()));
            Preview preview = Preview.of(Operation.ROLLBACK, SELECTION, broken, others, 100, null, full, 2000);
            assertEquals(1, preview.changedByOthers(), state);
            assertEquals(1, preview.contentsLost(), state);
            assertEquals(1, preview.appearingBlocks(), "counted as the log does");
            // What vanishes takes only the other half of its own along.
            assertEquals(Set.of(at(1)), Losses.places(Operation.RESTORE, broken));
            assertFalse(Preview.of(Operation.RESTORE, SELECTION, broken, others, 100, null, full, 2000).losesSomething(), state);
        });
        for (String state : List.of("minecraft:oak_stairs[facing=west,half=top,shape=straight]",
                "minecraft:red_bed[facing=north,occupied=false,part=head]", "")) {
            assertEquals(1, Losses.places(Operation.ROLLBACK, List.of(half(ChangeKind.BROKEN, "it", state))).size(), state);
        }
    }

    @Test
    void theOtherHalfOfWhatSomebodyElseBuiltIsTheirsToo() {
        // The log knows the owner's bed by its foot; its head is where the griefer's stone was.
        List<Change> bed = List.of(new Change(1600, "Owner", ChangeKind.PLACED, "red_bed", 1, "world", 1, 64, 1, false,
                "minecraft:red_bed[facing=north,occupied=false,part=foot]"));
        assertEquals(1, preview(Operation.ROLLBACK, List.of(undone(1500, ChangeKind.PLACED, "stone", 1)), bed).changedByOthers());
    }

    @Test
    void aBlockThatComesBackIsInTheWayOfAFrameInItsSpot() {
        List<Change> frame = List.of(change(1600, "Owner", ChangeKind.PLACED, "item_frame", 1, 64, 0));
        assertEquals(1, preview(Operation.ROLLBACK, List.of(undone(1500, ChangeKind.BROKEN, "stone", 1)), frame).changedByOthers());
        assertEquals(0, preview(Operation.ROLLBACK, List.of(undone(1500, ChangeKind.BROKEN, "armor_stand", 1)), frame).changedByOthers());
    }

    @Test
    void whereTooMuchHappenedToReadThereMayBeMore() {
        List<Change> mine = List.of(change(1500, "Griefer", ChangeKind.BROKEN, "stone", 1, 64, 0));
        List<Change> busy = List.of(change(1602, "Farmer", ChangeKind.BROKEN, "wheat", 7, 64, 0), change(1601, "Farmer", ChangeKind.BROKEN, "wheat", 8, 64, 0));
        Preview preview = Preview.of(Operation.ROLLBACK, SELECTION, mine, busy, 1, null, ALL, 2000);
        assertEquals(0, preview.changedByOthers());
        assertTrue(preview.losses().maybeMore());
        assertTrue(preview.costsOthers(), "it has to be confirmed as if there were some");
        assertFalse(Preview.of(Operation.ROLLBACK, SELECTION, mine, busy, 2, null, ALL, 2000).losses().maybeMore());

        // The last one read is older than all of it: nothing that matters is missing.
        List<Change> older = List.of(change(1602, "Farmer", ChangeKind.BROKEN, "wheat", 7, 64, 0), change(1499, "Farmer", ChangeKind.BROKEN, "wheat", 8, 64, 0));
        assertFalse(Preview.of(Operation.ROLLBACK, SELECTION, mine, older, 1, null, ALL, 2000).losses().maybeMore());
    }

    @Test
    void doneAlreadyIsNothingToDoUnlessItStoppedInTheMiddle() {
        List<Change> done = List.of(undone(1500, ChangeKind.BROKEN, "stone", 1));
        assertTrue(preview(Operation.ROLLBACK, done, List.of()).nothingToDo());
        assertFalse(preview(Operation.RESTORE, done, List.of()).nothingToDo());
        List<Change> unmarked = List.of(change(1500, "Griefer", ChangeKind.BROKEN, "stone", 1, 64, 0));
        assertTrue(Preview.of(Operation.RESTORE, SELECTION, unmarked, List.of(), 100, rollback(1800, 1, false), ALL, 2000).nothingToDo());
        assertFalse(Preview.of(Operation.RESTORE, SELECTION, unmarked, List.of(), 100, rollback(1800, 1, true), ALL, 2000).nothingToDo());
    }

    @Test
    void whereNothingIsLeftToDoNothingIsShownToChange() {
        List<Change> done = List.of(undone(1501, ChangeKind.PLACED, "chest", 17), undone(1500, ChangeKind.BROKEN, "stone", 1));
        Preview shown = preview(Operation.ROLLBACK, done, List.of(change(1600, "Owner", ChangeKind.PLACED, "bricks", 1, 64, 0))).asShown();

        assertEquals(0, shown.blocks());
        assertEquals(0, shown.chunks());
        assertEquals(0, shown.unloadedChunks());
        assertFalse(shown.losesSomething());
        assertEquals(2, shown.entries());
        assertEquals(2, shown.alreadyDone());
        assertTrue(shown.nothingToDo());

        Preview partly = preview(Operation.ROLLBACK, List.of(change(1700, "Griefer", ChangeKind.BROKEN, "dirt", 5, 64, 0), done.getLast()), List.of());
        assertEquals(partly, partly.asShown());
        Preview wayBack = Preview.of(Operation.RESTORE, SELECTION, List.of(change(1500, "Griefer", ChangeKind.BROKEN, "stone", 1, 64, 0)), List.of(),
                100, rollback(1800, 1, true), ALL, 2000);
        assertEquals(1, wayBack.asShown().blocks(), "nobody knows how far that one got");
        assertEquals(2, Preview.of(Operation.ROLLBACK, SELECTION, done, List.of(), 1, null, ALL, 2000).asShown().blocks(), "there is more than was read");
    }

    @Test
    void aRestoreSaysWhenItBringsBackMoreThanItsRollbackDid() {
        List<Change> done = List.of(
                new Change(1502, "Griefer", ChangeKind.BROKEN, "stone", 1, "world", 1, 64, 0, true),
                new Change(1501, "Griefer", ChangeKind.BROKEN, "stone", 1, "world", 2, 64, 0, true));
        assertEquals(1, Preview.of(Operation.RESTORE, SELECTION, done, List.of(), 100, rollback(1800, 1, false), ALL, 2000).doneByOthers());
        assertEquals(0, Preview.of(Operation.RESTORE, SELECTION, done, List.of(), 100, rollback(1800, 2, false), ALL, 2000).doneByOthers());
        assertEquals(0, Preview.of(Operation.RESTORE, SELECTION, done, List.of(), 100, null, ALL, 2000).doneByOthers());
    }

    @Test
    void tooManyAndNothing() {
        List<Change> rows = List.of(change(1502, "Griefer", ChangeKind.BROKEN, "stone", 1, 64, 0),
                change(1501, "Griefer", ChangeKind.BROKEN, "stone", 2, 64, 0));
        assertTrue(Preview.of(Operation.ROLLBACK, SELECTION, rows, List.of(), 1, null, ALL, 2000).tooMany());
        assertFalse(Preview.of(Operation.ROLLBACK, SELECTION, rows, List.of(), 2, null, ALL, 2000).tooMany());
        Preview nothing = preview(Operation.ROLLBACK, List.of(), List.of());
        assertTrue(nothing.empty());
        assertEquals(0, nothing.lowest());
    }
}
