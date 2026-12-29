package dev.universaladmin.coreprotect.log;

import static dev.universaladmin.coreprotect.MemoryLog.change;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChangeGroupsTest {

    @Test
    void theSameThingWithinAMinuteIsOneEntry() {
        List<Change> changes = new ArrayList<>();
        for (int i = 63; i >= 0; i--) {
            changes.add(change(600 + i % 60, "Griefer", ChangeKind.BROKEN, "stone", i % 8, 64, i / 8));
        }
        List<ChangeGroup> groups = ChangeGroups.of(changes);

        assertEquals(1, groups.size());
        assertEquals(64, groups.getFirst().amount());
        assertEquals(64, groups.getFirst().entries());
        assertEquals(changes.getFirst(), groups.getFirst().newest());
    }

    @Test
    void anotherPersonKindThingMinuteOrPlaceIsAnother() {
        Change first = change(659, "Griefer", ChangeKind.BROKEN, "stone", 0, 64, 0);
        List<ChangeGroup> groups = ChangeGroups.of(List.of(first,
                change(658, "Other", ChangeKind.BROKEN, "stone", 0, 64, 0),
                change(657, "Griefer", ChangeKind.PLACED, "stone", 0, 64, 0),
                change(656, "Griefer", ChangeKind.BROKEN, "dirt", 0, 64, 0),
                change(655, "Griefer", ChangeKind.BROKEN, "stone", 33, 64, 0),
                new Change(654, "Griefer", ChangeKind.BROKEN, "stone", 1, "world_nether", 0, 64, 0, false),
                change(599, "Griefer", ChangeKind.BROKEN, "stone", 0, 64, 0),
                change(598, "Griefer", ChangeKind.BROKEN, "stone", 1, 64, 0)));

        assertEquals(7, groups.size());
        assertEquals(2, groups.getLast().amount());
    }

    @Test
    void itemsAreCountedButTwoChestsStayTwoChests() {
        List<ChangeGroup> groups = ChangeGroups.of(List.of(
                new Change(610, "Griefer", ChangeKind.TAKEN, "diamond", 5, "world", 0, 64, 0, false),
                new Change(609, "Griefer", ChangeKind.TAKEN, "diamond", 7, "world", 0, 64, 0, false),
                new Change(608, "Griefer", ChangeKind.TAKEN, "diamond", 1, "world", 1, 64, 0, false)));

        assertEquals(List.of(12L, 1L), groups.stream().map(ChangeGroup::amount).toList());
    }

    @Test
    void whatWasRolledBackIsCountedApart() {
        ChangeGroup group = ChangeGroups.of(List.of(change(610, "Griefer", ChangeKind.BROKEN, "stone", 0, 64, 0),
                new Change(609, "Griefer", ChangeKind.BROKEN, "stone", 1, "world", 1, 64, 0, true))).getFirst();

        assertEquals(2, group.entries());
        assertEquals(1, group.undone());
        assertEquals(609, group.first());
    }
}
