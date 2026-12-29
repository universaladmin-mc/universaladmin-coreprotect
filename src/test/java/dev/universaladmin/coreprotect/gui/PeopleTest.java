package dev.universaladmin.coreprotect.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.status.Nicks;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PeopleTest {

    private static final Optional<Nicks.Nick> NICKED = Optional.of(new Nicks.Nick(UUID.randomUUID(), "Hidden", "Nick", null, null));

    @Test
    void somebodyUnderANickIsLookedUpWithBothNames() {
        assertEquals(List.of("Nick", "Hidden"), People.names(NICKED, "Hidden", true));
    }

    @Test
    void whoeverMayNotSeeThroughNicksDoesNotGetTheRealName() {
        assertEquals(List.of("Hidden"), People.names(NICKED, "Hidden", false));
    }

    @Test
    void everybodyElseHasOneName() {
        assertEquals(List.of("Nick"), People.names(Optional.empty(), "Nick", false));
    }
}
