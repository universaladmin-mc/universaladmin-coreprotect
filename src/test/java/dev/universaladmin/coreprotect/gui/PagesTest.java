package dev.universaladmin.coreprotect.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.coreprotect.MemoryLog;
import dev.universaladmin.coreprotect.TestMessages;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.Change;
import dev.universaladmin.coreprotect.log.ChangeKind;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.coreprotect.rollback.Preview;
import dev.universaladmin.coreprotect.rollback.Selection;
import dev.universaladmin.coreprotect.rollback.Site;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

class PagesTest {

    /** UniversalAdmin 2.5 and newer asks this again at every click and update of a page that is open. */
    @Test
    void areForThoseWhoMayLookUpOrRollBack() {
        Desk desk = desk(new TestMessages("en_US"));
        Area area = new Area("world", 0, 64, 0, 20);
        Player looker = viewer("universaladmin.coreprotect.lookup");
        Player roller = viewer("universaladmin.coreprotect.rollback");

        assertMayOpen(new HomePage(desk)::mayOpen, looker, roller);
        assertMayOpen(ChangesPage.at(desk, area, Duration.ofDays(1))::mayOpen, looker, roller);
        assertMayOpen(new PreviewPage(desk, Operation.ROLLBACK, new Selection(List.of("#tnt"), 1000, area), null, 0)::mayOpen, roller, looker);
    }

    /** Whoever may only roll back what one player did is not led into a form that refuses them. */
    @Test
    void aRollbackThatWouldBeRefusedIsNotOffered() {
        Desk desk = desk(new TestMessages("en_US"));
        Area area = new Area("world", 0, 64, 0, 20);
        Player admin = viewer("universaladmin.coreprotect.rollback");
        Player owner = viewer("universaladmin.coreprotect.rollback.everybody");
        PlayerRef griefer = new PlayerRef(UUID.randomUUID(), "Griefer");
        List<ChangesPage> tnt = new ArrayList<>();
        ChangesPage.open(desk, admin, "#TNT", Duration.ofDays(1), page -> tnt.add((ChangesPage) page));

        assertTrue(tnt.getFirst().rollbackNeedsMore(admin));
        assertFalse(tnt.getFirst().rollbackNeedsMore(owner));
        assertFalse(ChangesPage.of(desk, admin, griefer, Duration.ofDays(1)).rollbackNeedsMore(admin));
        assertFalse(ChangesPage.at(desk, area, Duration.ofDays(1)).rollbackNeedsMore(admin), "they can name a player in the form");

        PreviewPage everybody = new PreviewPage(desk, Operation.RESTORE, new Selection(List.of(), 1000, area), null, 3);
        assertTrue(everybody.needsMore(admin));
        assertFalse(everybody.needsMore(owner));
        assertTrue(new PreviewPage(desk, Operation.RESTORE, new Selection(List.of("#tnt"), 1000, area), griefer, 3).needsMore(admin));
        assertFalse(new PreviewPage(desk, Operation.RESTORE, new Selection(List.of("Griefer"), 1000, area), griefer, 3).needsMore(admin));
    }

    /** "Blocks that change: 3" above a button that says there is nothing to change. */
    @Test
    void whereNothingIsLeftToDoTheNumbersSaySo() {
        Area area = new Area("world", 0, 64, 0, 20);
        Selection selection = new Selection(List.of("Griefer"), 1000, area);
        List<Change> done = List.of(entry(1, true), entry(2, true), entry(3, true));
        List<Change> partly = List.of(entry(1, true), entry(2, false), entry(3, false));

        assertEquals("Come back: 0 | Vanish: 0 | Entries in the block log: 3 | Already rolled back: 3", numbers("en_US", selection, done));
        assertEquals("Kommen zurück: 0 | Verschwinden: 0 | Einträge im Block-Protokoll: 3 | Schon zurückgesetzt: 3", numbers("de_DE", selection, done));
        assertEquals("Come back: 3 | Vanish: 0 | Entries in the block log: 3 | Between height 64 and 64 | Already rolled back, will be set again: 1",
                numbers("en_US", selection, partly));
    }

    private static Change entry(int x, boolean rolledBack) {
        return new Change(1500, "Griefer", ChangeKind.BROKEN, "stone", 1, "world", x, 64, 0, rolledBack);
    }

    private static String numbers(String locale, Selection selection, List<Change> rows) {
        Preview preview = Preview.of(Operation.ROLLBACK, selection, rows, List.of(), 100, null,
                new Site(Set.of(new Preview.Chunk(0, 0)), Map.of(), Map.of(), MemoryLog.HOLDERS), 2000).asShown();
        return new PreviewPage(desk(new TestMessages(locale)), Operation.ROLLBACK, selection, null, 0).numbers(preview).stream()
                .map(PlainTextComponentSerializer.plainText()::serialize).collect(Collectors.joining(" | "));
    }

    static Desk desk(TestMessages messages) {
        ServiceRegistry services = new ServiceRegistry();
        UniversalAdmin platform = (UniversalAdmin) Proxy.newProxyInstance(PagesTest.class.getClassLoader(), new Class<?>[] {UniversalAdmin.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "messages" -> messages;
                    case "services" -> services;
                    default -> null;
                });
        return new Desk(platform, null, null, null, new Texts(messages));
    }

    private static void assertMayOpen(Predicate<Player> mayOpen, Player viewer, Player other) {
        assertEquals(List.of(true, false), List.of(mayOpen.test(viewer), mayOpen.test(other)));
    }

    static Player viewer(String permission) {
        return (Player) Proxy.newProxyInstance(PagesTest.class.getClassLoader(), new Class<?>[] {Player.class},
                (proxy, method, args) -> method.getName().equals("hasPermission") && permission.equals(args[0]));
    }
}
