package dev.universaladmin.coreprotect.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.coreprotect.CoreProtectPermissions;
import dev.universaladmin.coreprotect.CoreProtectSettings;
import dev.universaladmin.coreprotect.bridge.ReportPlaces;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.LogState;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.PlayerMenuEntry;
import dev.universaladmin.gui.PlayerMenuGroup;
import dev.universaladmin.gui.SelectionDialog;
import dev.universaladmin.permission.PermissionNode;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * "What happened there?" on the page of a report: who did what around the
 * place where it was made. The page shows the buttons of the reported
 * player's profile and does not say which report it is about, so this one is
 * only there on that page and finds the report by the title.
 */
public final class ReportEntry implements PlayerMenuEntry {

    private static final GuiPageId REPORT = GuiPageId.core("reports.detail");
    /** Griefing is often only found the next day. */
    private static final Duration BEFORE_THE_REPORT = Duration.ofDays(1);

    private final Desk desk;
    private final ReportPlaces places;

    public ReportEntry(Desk desk, ReportPlaces places) {
        this.desk = desk;
        this.places = places;
    }

    @Override
    public String id() {
        return "coreprotect:report-place";
    }

    @Override
    public PlayerMenuGroup group() {
        return PlayerMenuGroup.VIEW;
    }

    @Override
    public int order() {
        return 5; // before everything about the player: the place is why they were reported
    }

    @Override
    public PermissionNode permission() {
        return CoreProtectPermissions.LOOKUP;
    }

    @Override
    public boolean visible(Player viewer, PlayerRef target) {
        return places.available()
                && GuiView.of(viewer.getOpenInventory().getTopInventory()).filter(view -> view.pageId().equals(REPORT)).isPresent();
    }

    @Override
    public GuiItem icon(Player viewer, PlayerRef target) {
        GuiItem item = GuiItem.of(Material.SPYGLASS, desk.texts().text("coreprotect.report.name"),
                List.of(desk.texts().text("coreprotect.report.hint")));
        LogState state = desk.log().state();
        return state == LogState.READY ? item : item.unavailable(desk.texts().state(state, desk.log().version()));
    }

    @Override
    public void onClick(GuiClickContext context, PlayerRef target) {
        if (desk.log().state() != LogState.READY) {
            return;
        }
        Player viewer = context.viewer();
        String title = shownTitle(viewer);
        Consumer<List<ReportPlaces.Place>> next = GuiActions.ifStillThere(viewer, found -> choose(context, title, found));
        places.about(target.id()).whenComplete((found, error) ->
                desk.platform().scheduler().runOnMainThread(() -> next.accept(error == null ? found : List.of())));
    }

    /** What stands above the menu now; a page drawn into the window of the one before it only changes this title. */
    @SuppressWarnings("deprecation") // title() keeps the one the window was opened with
    private static String shownTitle(Player viewer) {
        return PlainTextComponentSerializer.plainText()
                .serialize(LegacyComponentSerializer.legacySection().deserialize(viewer.getOpenInventory().getTitle()));
    }

    private void choose(GuiClickContext click, String title, List<ReportPlaces.Place> found) {
        Player viewer = click.viewer();
        Optional<ReportPlaces.Place> shown = shown(found, title, place -> PlainTextComponentSerializer.plainText()
                .serialize(desk.texts().text("reports.gui.detail.title", Texts.number(place.report()))));
        if (shown.isPresent()) {
            open(click, shown.get());
            return;
        }
        List<ReportPlaces.Place> withPlace = found.stream().filter(place -> place.world() != null).toList();
        if (withPlace.isEmpty()) {
            viewer.sendMessage(desk.prefixed("coreprotect.report.no-place"));
            return;
        }
        SelectionDialog.open(viewer, desk.framework(), desk.messages(), desk.platform().scheduler(),
                desk.texts().text("coreprotect.report.choose"), withPlace, this::describe, this::open);
    }

    /**
     * The report the page is about: the only one there is, or the one its
     * title names. It does not if somebody has taken the number out of that
     * text, or behind "More".
     */
    static Optional<ReportPlaces.Place> shown(List<ReportPlaces.Place> found, String title, Function<ReportPlaces.Place, String> titleOf) {
        if (found.size() == 1) {
            return Optional.of(found.getFirst());
        }
        List<ReportPlaces.Place> matching = found.stream().filter(place -> title.equals(titleOf.apply(place))).toList();
        return matching.size() == 1 ? Optional.of(matching.getFirst()) : Optional.empty();
    }

    private GuiItem describe(ReportPlaces.Place place) {
        return GuiItem.of(Material.PAPER, desk.texts().text("reports.gui.detail.title", Texts.number(place.report())), List.of(
                desk.texts().text("coreprotect.report.reason", place.reason()),
                desk.texts().time(place.at(), desk.rollbacks().now()),
                desk.texts().text("coreprotect.field.place", place.world(), Texts.number(place.x()), Texts.number(place.y()), Texts.number(place.z()))));
    }

    private void open(GuiClickContext click, ReportPlaces.Place place) {
        Player viewer = click.viewer();
        if (place.world() == null) {
            viewer.sendMessage(desk.prefixed("coreprotect.report.no-place"));
            return;
        }
        if (place.server() != null && desk.platform().network().enabled()
                && !place.server().equalsIgnoreCase(desk.platform().network().serverName())) {
            viewer.sendMessage(desk.prefixed("coreprotect.report.other-server", place.server()));
            return;
        }
        if (Bukkit.getWorld(place.world()) == null) {
            viewer.sendMessage(desk.prefixed("command.error.world-not-found", place.world()));
            return;
        }
        Area area = new Area(place.world(), place.x(), place.y(), place.z(), desk.setting(CoreProtectSettings.LOOKUP_RADIUS));
        Duration needed = Duration.ofSeconds(Math.max(0, desk.rollbacks().now() - place.at())).plus(BEFORE_THE_REPORT);
        click.open(ChangesPage.at(desk, area, ChangesPage.spanFor(needed)));
    }
}
