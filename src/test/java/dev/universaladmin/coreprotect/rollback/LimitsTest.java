package dev.universaladmin.coreprotect.rollback;

import static dev.universaladmin.coreprotect.MemoryLog.change;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.action.ValidationError;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.ChangeKind;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LimitsTest {

    private static final Site SITE = new Site(Set.of(), Map.of(), Map.of(), Map.of());
    private static final long NOW = 1_000_000;
    private static final Limits LIMITS = new Limits(Duration.ofHours(24), 50, 10);

    private static Selection selection(long back, int radius) {
        return new Selection(List.of("Griefer"), NOW - back, new Area("world", 0, 64, 0, radius));
    }

    private static String check(Selection selection, boolean wayBack, long now) {
        return LIMITS.check(selection, wayBack, now).map(LimitsTest::key).orElse("allowed");
    }

    private static String check(Preview preview, long now) {
        return LIMITS.check(preview, false, now).map(LimitsTest::key).orElse("allowed");
    }

    private static String key(ValidationError error) {
        return error.messageKey().value();
    }

    @Test
    void timeAndRadiusAreLimited() {
        assertEquals("allowed", check(selection(86_400, 50), false, NOW));
        assertEquals("allowed", check(selection(86_400, 50), false, NOW + 30), "the time it takes to click");
        assertEquals("coreprotect.rollback.time-too-long", check(selection(90_000, 50), false, NOW));
        assertEquals("coreprotect.rollback.radius-too-big", check(selection(60, 51), false, NOW));
    }

    @Test
    void theWayBackStaysOpenAlthoughItGetsOlder() {
        assertEquals("allowed", check(selection(86_400, 50), true, NOW + 86_400));
        assertEquals("coreprotect.rollback.radius-too-big", check(selection(60, 51), true, NOW));
    }

    @Test
    void whatThePreviewShowsIsCheckedToo() {
        Preview preview = Preview.of(Operation.ROLLBACK, selection(3600, 10),
                List.of(change(NOW - 10, "Griefer", ChangeKind.BROKEN, "stone", 0, 64, 0)), List.of(), 10, null, SITE, NOW);
        assertEquals("allowed", check(preview, NOW + 600));
        assertEquals("coreprotect.rollback.preview-old", check(preview, NOW + 601));
        assertEquals("coreprotect.rollback.nothing", check(Preview.of(Operation.ROLLBACK, selection(3600, 10), List.of(), List.of(),
                10, null, SITE, NOW), NOW));
        assertEquals("coreprotect.rollback.too-many", check(Preview.of(Operation.ROLLBACK, selection(3600, 10),
                List.of(change(NOW - 10, "Griefer", ChangeKind.BROKEN, "stone", 0, 64, 0)), List.of(), 0, null, SITE, NOW), NOW));
    }
}
