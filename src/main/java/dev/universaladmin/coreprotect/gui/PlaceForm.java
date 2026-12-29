package dev.universaladmin.coreprotect.gui;

import dev.universaladmin.command.Arguments;
import dev.universaladmin.coreprotect.CoreProtectSettings;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.gui.GuiForm;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** Asks for the middle and the size of an area to look at. */
final class PlaceForm {

    private final Desk desk;

    PlaceForm(Desk desk) {
        this.desk = desk;
    }

    static Area around(Player viewer, int radius) {
        Location at = viewer.getLocation();
        return new Area(viewer.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ(), radius);
    }

    /** @param now what is looked at so far, {@code null} for everywhere */
    void open(Player viewer, Area now, Consumer<Area> chosen, Runnable cancelled) {
        Area start = now != null ? now : around(viewer, desk.setting(CoreProtectSettings.LOOKUP_RADIUS));
        show(viewer, start, String.valueOf(start.x()), String.valueOf(start.z()), null, chosen, cancelled);
    }

    private void show(Player viewer, Area start, String x, String z, Component problem, Consumer<Area> chosen, Runnable cancelled) {
        Texts texts = desk.texts();
        List<GuiForm.Option> worlds = Bukkit.getWorlds().stream().map(World::getName)
                .map(name -> new GuiForm.Option(name, Component.text(name))).toList();
        GuiForm.Builder form = GuiForm.builder(texts.text("coreprotect.place-form.title"));
        form.message(texts.text("coreprotect.place-form.intro"));
        if (problem != null) {
            form.message(problem);
        }
        form.choice("world", texts.text("coreprotect.place-form.world"), worlds, start.world())
                .text("x", texts.text("coreprotect.place-form.x"), x, 9)
                .text("z", texts.text("coreprotect.place-form.z"), z, 9)
                .number("radius", texts.text("coreprotect.form.radius"), 1, CoreProtectSettings.WIDEST, 1, start.radius())
                .open(viewer, texts.text("coreprotect.place-form.submit"), texts.text("gui.cancel"), response -> {
                    OptionalInt atX = Arguments.integer(response.text("x"));
                    OptionalInt atZ = Arguments.integer(response.text("z"));
                    int radius = Math.max(1, Math.round(response.number("radius")));
                    if (atX.isEmpty() || atZ.isEmpty()) {
                        String wrong = atX.isEmpty() ? response.text("x") : response.text("z");
                        show(viewer, new Area(response.choice("world"), start.x(), start.y(), start.z(), radius), response.text("x"),
                                response.text("z"), texts.text("command.error.invalid-number", wrong), chosen, cancelled);
                        return;
                    }
                    chosen.accept(new Area(response.choice("world"), atX.getAsInt(), start.y(), atZ.getAsInt(), radius));
                }, cancelled);
    }
}
