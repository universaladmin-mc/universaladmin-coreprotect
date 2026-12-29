package dev.universaladmin.coreprotect.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.rollback.Selection;
import dev.universaladmin.status.Nicks;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PeopleTest {

    private static final Optional<Nicks.Nick> NICKED = Optional.of(new Nicks.Nick(UUID.randomUUID(), "Hidden", "Nick", null, null));

    @Test
    void somebodyUnderANickIsLookedUpWithBothNames() {
        assertEquals(List.of("Hidden", "Nick"), People.names(NICKED, "Hidden", true));
    }

    @Test
    void whoeverMayNotSeeThroughNicksDoesNotGetTheRealName() {
        assertEquals(List.of("Hidden"), People.names(NICKED, "Hidden", false));
    }

    @Test
    void theWayBackIsAboutTheNameOfToday() {
        PlayerRef player = new PlayerRef(UUID.randomUUID(), "Old");
        Selection then = new Selection(List.of("Hidden", "Old"), 1000, new Area("world", 0, 64, 0, 20), player);
        assertEquals(then, then.calledNow("Old", false));

        Selection today = then.calledNow("New", true);
        assertEquals(List.of("Hidden", "New"), today.names(), "somebody else is called Old by now");
        assertEquals(new PlayerRef(player.id(), "New"), today.player());
        assertEquals(List.of("Hidden", "New", "Old"), then.calledNow("New", false).names(), "not seen here since: the log still has the old one");

        Selection cause = new Selection(List.of("#tnt"), 1000, then.area());
        assertEquals(cause, cause.calledNow("New", false));
    }

    @Test
    void everybodyElseHasOneName() {
        assertEquals(List.of("Nick"), People.names(Optional.empty(), "Nick", false));
    }
}
