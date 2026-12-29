package dev.universaladmin.coreprotect.gui;

import dev.universaladmin.coreprotect.CoreProtectPermissions;
import dev.universaladmin.coreprotect.CoreProtectSettings;
import dev.universaladmin.coreprotect.log.LogState;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.coreprotect.rollback.RollbackRecord;
import dev.universaladmin.coreprotect.rollback.RollbackService;
import dev.universaladmin.coreprotect.rollback.Selection;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPage;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiTextInput;
import dev.universaladmin.gui.SelectionDialog;
import dev.universaladmin.localization.LocaleScope;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** The way in from the main menu: look something up, roll something back, and take back what was rolled back. */
public final class HomePage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.of("coreprotect", "home");

    /** What a lookup shows at first. */
    public static final Duration FIRST_SPAN = Duration.ofDays(1);

    /** How many earlier rollbacks fit into their row. */
    private static final int LATEST = GuiLayout.COLUMNS - 1;

    private final Desk desk;

    public HomePage(Desk desk) {
        super(ID, desk.framework(), desk.messages());
        this.desk = desk;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return viewer.hasPermission(CoreProtectPermissions.LOOKUP.value());
    }

    @Override
    protected Component title(Player viewer) {
        return text("coreprotect.home.title");
    }

    /** What runs changes by itself. */
    @Override
    public boolean live() {
        return true;
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        Player viewer = context.viewer();
        LogState state = desk.log().state();
        GuiRows.place(context.view(), viewer, 0, 0, GuiGlass.LIGHT_BLUE, text("coreprotect.home.row-status"), status(state));
        GuiRows.place(context.view(), viewer, 1, 0, GuiGlass.BLUE, text("coreprotect.home.row-look"), List.of(
                button(state, Material.COMPASS, "coreprotect.home.here", CoreProtectPermissions.LOOKUP, click -> click.open(ChangesPage.at(desk,
                        PlaceForm.around(click.viewer(), desk.setting(CoreProtectSettings.LOOKUP_RADIUS)), FIRST_SPAN))),
                button(state, Material.NAME_TAG, "coreprotect.home.player", CoreProtectPermissions.LOOKUP, this::askPlayer)));
        GuiRows.place(context.view(), viewer, 2, 0, GuiGlass.RED, text("coreprotect.home.row-change"), List.of(
                button(state, Material.TNT, "coreprotect.home.rollback", CoreProtectPermissions.ROLLBACK, click -> form(click, Operation.ROLLBACK)),
                button(state, Material.GOLDEN_APPLE, "coreprotect.home.restore", CoreProtectPermissions.ROLLBACK, click -> form(click, Operation.RESTORE))));
        List<RollbackRecord> done = desk.rollbacks().history().all();
        List<GuiButton> latest = new ArrayList<>();
        done.stream().limit(done.size() > LATEST ? LATEST - 1 : LATEST).forEach(entry -> latest.add(
                new GuiButton(item(state, entry), CoreProtectPermissions.ROLLBACK, click -> undo(click, entry))));
        if (done.size() > LATEST) {
            latest.add(new GuiButton(GuiItem.of(Material.BOOK, text("coreprotect.home.all", Texts.number(done.size()))),
                    CoreProtectPermissions.ROLLBACK, click -> SelectionDialog.open(click.viewer(), framework, messages, desk.platform().scheduler(),
                            text("coreprotect.home.row-latest"), done, entry -> item(desk.log().state(), entry), this::undo)));
        }
        GuiRows.place(context.view(), viewer, 3, 0, GuiGlass.PURPLE, text("coreprotect.home.row-latest"), latest);
    }

    private List<GuiButton> status(LogState state) {
        List<GuiButton> tiles = new ArrayList<>();
        String version = desk.log().version();
        tiles.add(GuiButton.display(state == LogState.READY
                ? GuiItem.of(Material.LIME_DYE, text("coreprotect.home.ready", version))
                : GuiItem.of(Material.RED_DYE, text("coreprotect.home.not-ready"), List.of(desk.texts().state(state, version)))));
        desk.rollbacks().running().ifPresent(running -> tiles.add(GuiButton.display(running(running))));
        return tiles;
    }

    private GuiItem running(RollbackService.Running running) {
        return GuiItem.of(Material.CLOCK, text("coreprotect.home.running." + running.operation().key(), desk.texts().who(running.selection())),
                List.of(text("coreprotect.field.by", running.by()), desk.texts().area(running.selection().area()),
                        text("coreprotect.preview.entries", Texts.number(running.entries())),
                        text("coreprotect.home.running-since", Texts.ago(running.since(), desk.rollbacks().now()))));
    }

    /** Grey, with the reason, while the log cannot be asked. */
    private GuiButton button(LogState state, Material icon, String key, dev.universaladmin.permission.PermissionNode permission,
            Consumer<GuiClickContext> click) {
        GuiItem item = GuiItem.of(icon, text(key), List.of(text(key + "-hint")));
        return state == LogState.READY ? new GuiButton(item, permission, click::accept)
                : new GuiButton(item.unavailable(desk.texts().state(state, desk.log().version())), permission, ignored -> { });
    }

    private void askPlayer(GuiClickContext click) {
        Player viewer = click.viewer();
        GuiTextInput.request(viewer, text("coreprotect.home.player"), text("coreprotect.home.player-label"), "",
                text("gui.search.submit"), text("gui.cancel"), name -> ChangesPage.open(desk, viewer, name.trim(), FIRST_SPAN, click::open),
                () -> open(viewer));
    }

    private void form(GuiClickContext click, Operation operation) {
        new RollbackForm(desk, operation, click::open, () -> open(click.viewer())).open(click.viewer(), "", Duration.ZERO, null);
    }

    private GuiItem item(LogState state, RollbackRecord entry) {
        List<Component> lore = new ArrayList<>();
        lore.add(text("coreprotect.field.by", entry.by()));
        lore.add(desk.texts().time(entry.at(), desk.rollbacks().now()));
        lore.add(desk.texts().area(entry.selection().area()));
        lore.add(text("coreprotect.preview.entries", Texts.number(entry.entries())));
        if (entry.partial()) {
            lore.add(text("coreprotect.home.partial"));
        }
        String key = "coreprotect.home.done." + entry.operation().key();
        Material icon = entry.operation() == Operation.ROLLBACK ? Material.TNT : Material.GOLDEN_APPLE;
        Component name = text(key, Texts.number(entry.id()), desk.texts().who(entry.selection()));
        if (entry.undone()) {
            lore.add(text("coreprotect.home.undone", Texts.number(entry.undoneBy())));
            return GuiItem.of(Material.GUNPOWDER, name, lore);
        }
        Optional<RollbackRecord> stopped = desk.rollbacks().history().stoppedOver(entry.id());
        lore.add(stopped.isPresent() ? text("coreprotect.home.stopped-first", Texts.number(stopped.get().id()))
                : state == LogState.READY ? text("coreprotect.home.click-undo") : desk.texts().state(state, desk.log().version()));
        return GuiItem.of(icon, name, lore);
    }

    private void undo(GuiClickContext click, RollbackRecord entry) {
        if (desk.log().state() == LogState.READY && undoable(desk, entry.id()).isPresent()
                && desk.rollbacks().history().stoppedOver(entry.id()).isEmpty()) {
            undo(desk, click.viewer(), entry, click::open);
        }
    }

    /** The preview of the way back: exactly the same selection, the other way round. */
    public static void undo(Desk desk, Player viewer, RollbackRecord entry, Consumer<GuiPage> opener) {
        String locale = LocaleScope.current();
        People.today(desk.platform(), entry.selection()).whenComplete((today, error) -> desk.platform().scheduler().runOnMainThread(() ->
                LocaleScope.run(locale, () -> {
                    if (viewer.isOnline()) {
                        Selection selection = error == null ? today : entry.selection();
                        opener.accept(new PreviewPage(desk, entry.operation().opposite(), selection, selection.player(), entry.id()));
                    }
                })));
    }

    /** The one that {@code /admin blocks undo} means. */
    public static Optional<RollbackRecord> undoable(Desk desk, Integer id) {
        return (id == null ? desk.rollbacks().history().latest() : desk.rollbacks().history().find(id)).filter(entry -> !entry.undone());
    }
}
