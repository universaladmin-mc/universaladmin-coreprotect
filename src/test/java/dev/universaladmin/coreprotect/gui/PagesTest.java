package dev.universaladmin.coreprotect.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.coreprotect.rollback.Selection;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.List;
import java.util.function.Predicate;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

class PagesTest {

    /** UniversalAdmin 2.5 and newer asks this again at every click and update of a page that is open. */
    @Test
    void areForThoseWhoMayLookUpOrRollBack() {
        UniversalAdmin platform = (UniversalAdmin) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {UniversalAdmin.class},
                (proxy, method, args) -> null);
        Desk desk = new Desk(platform, null, null, null, null);
        Area area = new Area("world", 0, 64, 0, 20);
        Player looker = viewer("universaladmin.coreprotect.lookup");
        Player roller = viewer("universaladmin.coreprotect.rollback");

        assertMayOpen(new HomePage(desk)::mayOpen, looker, roller);
        assertMayOpen(ChangesPage.at(desk, area, Duration.ofDays(1))::mayOpen, looker, roller);
        assertMayOpen(new PreviewPage(desk, Operation.ROLLBACK, new Selection(List.of("#tnt"), 1000, area), null, 0)::mayOpen, roller, looker);
    }

    private static void assertMayOpen(Predicate<Player> mayOpen, Player viewer, Player other) {
        assertEquals(List.of(true, false), List.of(mayOpen.test(viewer), mayOpen.test(other)));
    }

    private static Player viewer(String permission) {
        return (Player) Proxy.newProxyInstance(PagesTest.class.getClassLoader(), new Class<?>[] {Player.class},
                (proxy, method, args) -> method.getName().equals("hasPermission") && permission.equals(args[0]));
    }
}
