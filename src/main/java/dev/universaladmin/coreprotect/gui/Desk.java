package dev.universaladmin.coreprotect.gui;

import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.coreprotect.log.BlockLog;
import dev.universaladmin.coreprotect.log.LookupGate;
import dev.universaladmin.coreprotect.rollback.RollbackService;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.settings.SettingKey;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** What every page of this extension works with. */
public record Desk(UniversalAdmin platform, BlockLog log, LookupGate gate, RollbackService rollbacks, Texts texts) {

    GuiFramework framework() {
        return platform.guiFramework();
    }

    MessageService messages() {
        return platform.messages();
    }

    public <T> T setting(SettingKey<T> key) {
        return platform.settings().get(key);
    }

    /** A chat line, for a player whose language is the current one. */
    Component prefixed(String key, Object... args) {
        return texts.text("command.prefix").append(texts.text(key, args));
    }

    /** Asks the log in the background; {@code answer} comes back on the main thread, in the language it was asked in. */
    <T> void ask(Player viewer, LookupGate.Task<T> task, Consumer<LookupGate.Answer<T>> answer) {
        String locale = LocaleScope.current();
        gate.ask(viewer.getUniqueId(), task,
                result -> platform.scheduler().runOnMainThread(() -> LocaleScope.run(locale, () -> answer.accept(result))));
    }
}
