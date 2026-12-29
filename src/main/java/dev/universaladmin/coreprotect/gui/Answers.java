package dev.universaladmin.coreprotect.gui;

import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.coreprotect.log.LookupGate;
import dev.universaladmin.gui.GuiItem;
import java.util.List;

/** Everything that can keep a lookup from giving an answer, as an item that says what to do about it. */
final class Answers {

    private Answers() {
    }

    static GuiItem problem(Desk desk, LookupGate.Answer<?> answer) {
        Texts texts = desk.texts();
        return switch (answer) {
            case LookupGate.Refused<?> refused -> item(desk, "coreprotect.lookup.refused",
                    List.of(texts.state(refused.state(), desk.log().version())));
            case LookupGate.TimedOut<?> timedOut -> item(desk, "coreprotect.lookup.timed-out",
                    List.of(texts.text("coreprotect.lookup.timed-out-hint", DurationParser.format(timedOut.limit()))));
            case LookupGate.Busy<?> busy -> item(desk, "coreprotect.lookup.busy", List.of(texts.text("coreprotect.lookup.busy-hint")));
            default -> item(desk, "gui.error", List.of());
        };
    }

    private static GuiItem item(Desk desk, String key, List<net.kyori.adventure.text.Component> lore) {
        return GuiItem.of(desk.framework().icons().error(), desk.texts().text(key), lore);
    }
}
