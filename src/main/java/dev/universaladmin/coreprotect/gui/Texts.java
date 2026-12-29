package dev.universaladmin.coreprotect.gui;

import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.Change;
import dev.universaladmin.coreprotect.log.ChangeKind;
import dev.universaladmin.coreprotect.log.LogState;
import dev.universaladmin.coreprotect.rollback.Selection;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;

/** How this extension names things, places and times - the same everywhere. */
public final class Texts {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private final MessageService messages;

    public Texts(MessageService messages) {
        this.messages = messages;
    }

    public MessageService messages() {
        return messages;
    }

    public Component text(String key, Object... args) {
        return ComponentMessages.render(messages.get(MessageKey.of(key), args));
    }

    /** A text of ours as an argument of another one. */
    public Object part(String key, Object... args) {
        return MessageService.markup(messages.get(MessageKey.of(key), args));
    }

    /** A block, item or creature under the name the reader's game has for it. */
    public Object thing(String what, ChangeKind kind) {
        String key = translationKey(what, kind);
        return key == null ? what : MessageService.markup("<lang:" + key + ">");
    }

    private static String translationKey(String what, ChangeKind kind) {
        try {
            if (kind == ChangeKind.KILLED) {
                return EntityType.valueOf(what.toUpperCase(Locale.ROOT)).translationKey();
            }
            Material material = Material.getMaterial(what.toUpperCase(Locale.ROOT));
            return material == null ? null : material.translationKey();
        } catch (IllegalArgumentException unknown) {
            return null; // gone from this version of the game
        }
    }

    /** An item that looks like it. */
    static Material icon(String what, ChangeKind kind) {
        String name = what.toUpperCase(Locale.ROOT);
        if (kind == ChangeKind.KILLED) {
            Material egg = Material.getMaterial(name + "_SPAWN_EGG");
            return egg != null ? egg : name.equals("PLAYER") ? Material.PLAYER_HEAD : Material.SKELETON_SKULL;
        }
        Material material = Material.getMaterial(name);
        if (material == null || material.isAir()) {
            return Material.PAPER;
        }
        if (material.isItem()) {
            return material;
        }
        // Wall torches, crops, ... are blocks without an item of their own.
        Material placed = material.createBlockData().getPlacementMaterial();
        return placed.isItem() && !placed.isAir() ? placed : Material.PAPER;
    }

    /** What {@code seconds} since 1970 was how long ago, without units too small to matter. */
    static String ago(long time, long now) {
        long seconds = Math.max(0, now - time);
        long unit = seconds >= Duration.ofDays(1).toSeconds() ? 3600 : seconds >= 3600 ? 60 : 1;
        return DurationParser.format(Duration.ofSeconds(seconds - seconds % unit));
    }

    static String date(long time) {
        return DATE_TIME.format(Instant.ofEpochSecond(time));
    }

    Component time(long time, long now) {
        return text("coreprotect.field.time", ago(time, now), date(time));
    }

    Component place(Change change) {
        return text("coreprotect.field.place", change.world(), number(change.x()), number(change.y()), number(change.z()));
    }

    Component area(Area area) {
        return text("coreprotect.field.area", area.world(), number(area.x()), number(area.z()), number(area.radius()));
    }

    /** Whose changes a selection is about, as an argument. */
    Object who(Selection selection) {
        return selection.everybody() ? part("coreprotect.everybody") : selection.who();
    }

    /** Why the log cannot be asked. */
    public Component state(LogState state, String version) {
        return text(state == LogState.READY ? "coreprotect.lookup.no-answer" : state.messageKey(), version);
    }

    static String number(long value) {
        return String.valueOf(value);
    }
}
