package dev.universaladmin.coreprotect.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.coreprotect.bridge.ReportPlaces;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ReportEntryTest {

    private static final ReportPlaces.Place NEWER = new ReportPlaces.Place(2, "house", "world", 500, 64, 500, null, 2000);
    private static final ReportPlaces.Place OLDER = new ReportPlaces.Place(1, "garden", "world", 400, 64, 400, null, 1000);

    @Test
    void theTitleSaysWhichReportItIs() {
        assertEquals(Optional.of(OLDER), ReportEntry.shown(List.of(NEWER, OLDER), "Report #1", place -> "Report #" + place.report()));
        assertEquals(Optional.empty(), ReportEntry.shown(List.of(NEWER, OLDER), "Report #7", place -> "Report #" + place.report()));
    }

    @Test
    void aTitleWithoutTheNumberSaysNothing() {
        assertEquals(Optional.empty(), ReportEntry.shown(List.of(NEWER, OLDER), "Report", place -> "Report"));
        assertEquals(Optional.of(OLDER), ReportEntry.shown(List.of(OLDER), "Report", place -> "Report"), "there is only one it can be");
        assertEquals(Optional.of(OLDER), ReportEntry.shown(List.of(OLDER), "More", place -> "Report #" + place.report()), "behind More, too");
    }
}
