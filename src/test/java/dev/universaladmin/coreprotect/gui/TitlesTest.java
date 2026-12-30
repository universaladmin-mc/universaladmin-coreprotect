package dev.universaladmin.coreprotect.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.coreprotect.TestMessages;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.coreprotect.rollback.Selection;
import dev.universaladmin.gui.GuiPage;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A chest has room for 168 pixels; the rest of a title runs out of the window. */
class TitlesTest {

    /** In the game's own font. */
    private static int width(Component title) {
        String text = PlainTextComponentSerializer.plainText().serialize(title);
        boolean bold = title.decoration(TextDecoration.BOLD) == TextDecoration.State.TRUE;
        return text.chars().map(TitlesTest::width).sum() + (bold ? text.length() : 0);
    }

    private static int width(int letter) {
        return switch (letter) {
            case '!', '\'', ',', '.', ':', ';', 'i', '|' -> 2;
            case '`', 'l' -> 3;
            case ' ', '"', '(', ')', '*', 'I', '[', ']', 't', '{', '}' -> 4;
            case '<', '>', 'f', 'k' -> 5;
            case '@', '~' -> 7;
            default -> 6;
        };
    }

    @Test
    void isMeasuredAsInTheGame() {
        assertEquals(178, width(Component.text("Was hat Wolfgang_Mueller gemacht?")));
        assertEquals(92, width(Component.text("Block-Protokoll").decorate(TextDecoration.BOLD)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"en_US", "de_DE"})
    void fitTheWindow(String locale) {
        Desk desk = PagesTest.desk(new TestMessages(locale));
        Area corner = new Area("world", -29_999_984, 64, -29_999_984, 20);
        List<Component> titles = new ArrayList<>(List.of(new HomePage(desk).title(null), desk.texts().text("coreprotect.home.row-latest"),
                desk.texts().text("coreprotect.report.choose"), ChangesPage.at(desk, corner, Duration.ZERO).title(null)));
        for (Operation operation : Operation.values()) {
            titles.add(new PreviewPage(desk, operation, new Selection(List.of("Griefer"), 1000, corner), null, 0).title(null));
        }
        for (String name : List.of("Wolfgang_Mueller", "WWWWWWWWWWWWWWWW")) {
            ChangesPage.open(desk, null, "#" + name.substring(1), Duration.ZERO, page -> titles.add(titleOf(page)));
            titles.add(ChangesPage.of(desk, PagesTest.viewer(""), new PlayerRef(UUID.randomUUID(), name), Duration.ZERO).title(null));
        }

        assertEquals(10, titles.size());
        for (Component title : titles) {
            assertTrue(width(title) <= 168, PlainTextComponentSerializer.plainText().serialize(title) + ": " + width(title));
        }
    }

    private static Component titleOf(GuiPage page) {
        return ((ChangesPage) page).title(null);
    }
}
