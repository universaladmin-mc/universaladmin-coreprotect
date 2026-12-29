package dev.universaladmin.coreprotect.gui;

import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.time.DurationParseException;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.coreprotect.CoreProtectPermissions;
import dev.universaladmin.coreprotect.CoreProtectSettings;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.LogNames;
import dev.universaladmin.coreprotect.rollback.Limits;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.coreprotect.rollback.Selection;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.GuiPage;
import dev.universaladmin.localization.LocaleScope;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** Asks whose blocks to roll back or restore, how far back and how far around; leads to the preview and nowhere else. */
public final class RollbackForm {

    private static final Duration DEFAULT_TIME = Duration.ofDays(1);

    /**
     * What is filled in.
     *
     * @param place an area to choose instead of the viewer's own position, or {@code null}
     * @param here  whether the viewer's own position is chosen
     */
    private record Draft(String player, String time, int radius, Area place, boolean here) {
    }

    private final Desk desk;
    private final Operation operation;
    private final Consumer<GuiPage> opener;
    private final Runnable cancelled;

    /** @param opener shows the preview, @param cancelled what to go back to */
    public RollbackForm(Desk desk, Operation operation, Consumer<GuiPage> opener, Runnable cancelled) {
        this.desk = desk;
        this.operation = operation;
        this.opener = opener;
        this.cancelled = cancelled;
    }

    /**
     * @param player filled in as the player, {@code ""} for nobody
     * @param time   filled in as the time, zero for no idea
     * @param place  a place to offer besides the viewer's own position, or {@code null}
     */
    public void open(Player viewer, String player, Duration time, Area place) {
        Limits limits = desk.rollbacks().limits();
        Duration start = time.isZero() ? DEFAULT_TIME : time;
        if (start.compareTo(limits.maxTime()) > 0) {
            start = limits.maxTime();
        }
        int radius = place != null ? place.radius() : desk.setting(CoreProtectSettings.LOOKUP_RADIUS);
        show(viewer, new Draft(player, DurationParser.format(start).replace(" ", ""), Math.min(radius, limits.maxRadius()), place, place == null), null);
    }

    private void show(Player viewer, Draft draft, Component problem) {
        Texts texts = desk.texts();
        Limits limits = desk.rollbacks().limits();
        String own = "coreprotect.form." + operation.key();
        GuiForm.Builder form = GuiForm.builder(texts.text(own + ".title")).message(texts.text(own + ".intro"));
        form.message(texts.text("coreprotect.form.limits", DurationParser.format(limits.maxTime()), Texts.number(limits.maxRadius())));
        if (problem != null) {
            form.message(problem);
        }
        boolean everybody = viewer.hasPermission(CoreProtectPermissions.ROLLBACK_EVERYBODY.value());
        form.text("player", texts.text(everybody ? "coreprotect.form.player-or-everybody" : "coreprotect.form.player"), draft.player(), 40)
                .text("time", texts.text("coreprotect.form.time"), draft.time(), 20)
                // A slider needs two ends; the limit is checked again behind it.
                .number("radius", texts.text("coreprotect.form.radius"), 1, Math.max(2, limits.maxRadius()), 1, draft.radius());
        if (draft.place() != null) {
            Area place = draft.place();
            List<GuiForm.Option> places = new ArrayList<>();
            places.add(new GuiForm.Option("place", texts.text("coreprotect.form.at-place", place.world(), Texts.number(place.x()), Texts.number(place.z()))));
            places.add(new GuiForm.Option("here", texts.text("coreprotect.form.at-me")));
            form.choice("middle", texts.text("coreprotect.form.middle"), places, draft.here() ? "here" : "place");
        }
        form.open(viewer, texts.text("coreprotect.form.submit"), texts.text("gui.cancel"), response -> submit(viewer, draft, response), cancelled);
    }

    private void submit(Player viewer, Draft before, GuiForm.Response response) {
        boolean here = before.place() == null || response.choice("middle").equals("here");
        int radius = Math.max(1, Math.round(response.number("radius")));
        Draft draft = new Draft(response.text("player").trim(), response.text("time").trim(), radius, before.place(), here);
        Texts texts = desk.texts();

        Duration time;
        try {
            Optional<Duration> parsed = DurationParser.parse(draft.time());
            if (parsed.isEmpty()) {
                throw new DurationParseException("A rollback needs a time");
            }
            time = parsed.get();
        } catch (DurationParseException e) {
            show(viewer, draft, texts.text("command.error.invalid-duration", draft.time()));
            return;
        }
        Area area = here ? PlaceForm.around(viewer, radius) : before.place().withRadius(radius);
        long since = desk.rollbacks().now() - time.toSeconds();

        String name = draft.player();
        boolean cause = LogNames.isCause(name);
        if (name.isEmpty() || cause) {
            if (!viewer.hasPermission(CoreProtectPermissions.ROLLBACK_EVERYBODY.value())) {
                show(viewer, draft, texts.text("coreprotect.rollback.needs-player"));
                return;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            if (cause && !LogNames.valid(lower)) {
                show(viewer, draft, texts.text("command.error.player-not-found", name));
                return;
            }
            preview(viewer, draft, new Selection(cause ? List.of(lower) : List.of(), since, area), null);
            return;
        }
        String locale = LocaleScope.current();
        People.find(desk.platform(), name).whenComplete((found, error) -> desk.platform().scheduler().runOnMainThread(() ->
                LocaleScope.run(locale, () -> {
                    if (!viewer.isOnline()) {
                        return;
                    }
                    if (error == null && found.isPresent()) {
                        PlayerRef target = found.get();
                        preview(viewer, draft, new Selection(People.names(desk.platform(), viewer, target), since, area,
                                new PlayerRef(target.id(), People.recorded(target))), target);
                    } else if (LogNames.valid(name) && viewer.hasPermission(CoreProtectPermissions.ROLLBACK_EVERYBODY.value())) {
                        // Only the log remembers them: nobody can say whether one may act against them.
                        preview(viewer, draft, new Selection(List.of(name), since, area), null);
                    } else {
                        show(viewer, draft, texts.text("command.error.player-not-found", name));
                    }
                })));
    }

    private void preview(Player viewer, Draft draft, Selection selection, PlayerRef target) {
        Optional<ValidationError> refused = desk.rollbacks().limits().check(selection, false, desk.rollbacks().now());
        if (refused.isPresent()) {
            ValidationError error = refused.get();
            show(viewer, draft, desk.texts().text(error.messageKey().value(), error.messageArgs().toArray()));
            return;
        }
        opener.accept(new PreviewPage(desk, operation, selection, target, 0));
    }
}
