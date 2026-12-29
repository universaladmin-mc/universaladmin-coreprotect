package dev.universaladmin.coreprotect.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class TextsTest {

    @Test
    void theLongerAgoTheRougher() {
        long now = 10_000_000;
        assertEquals("45s", Texts.ago(now - 45, now));
        assertEquals("3m 5s", Texts.ago(now - 185, now));
        assertEquals("2h 3m", Texts.ago(now - 7385, now));
        assertEquals("1d 1h", Texts.ago(now - 90_061, now));
        assertEquals("0s", Texts.ago(now + 5, now), "a clock that is a little off");
    }

    @Test
    void aReportIsLookedAtFarEnoughBack() {
        assertEquals(Duration.ofDays(3), ChangesPage.spanFor(Duration.ofDays(1).plusMinutes(5)));
        assertEquals(Duration.ofDays(28), ChangesPage.spanFor(Duration.ofDays(8)));
        assertEquals(Duration.ZERO, ChangesPage.spanFor(Duration.ofDays(31)), "zero is everything");
    }
}
