package dev.universaladmin.coreprotect.gui;

import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.coreprotect.CoreProtectPermissions;
import dev.universaladmin.coreprotect.CoreProtectSettings;
import dev.universaladmin.coreprotect.action.CoreProtectActions;
import dev.universaladmin.coreprotect.action.TeleportAction;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.Change;
import dev.universaladmin.coreprotect.log.ChangeGroup;
import dev.universaladmin.coreprotect.log.ChangeGroups;
import dev.universaladmin.coreprotect.log.ChangeKind;
import dev.universaladmin.coreprotect.log.ChangeReader;
import dev.universaladmin.coreprotect.log.LogNames;
import dev.universaladmin.coreprotect.log.LookupGate;
import dev.universaladmin.coreprotect.log.Query;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiClickType;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPage;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.Pagination;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.status.Nicks;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * What somebody did, or what happened at a place, newest first. Opened anew
 * for everyone who looks: filters, position and what was read so far belong
 * to this one list.
 */
public final class ChangesPage extends AbstractGuiPage {

    private static final GuiPageId ID = GuiPageId.of("coreprotect", "changes");

    private static final int KIND_SLOT = GuiLayout.TOOL_LEFT_1;
    private static final int TIME_SLOT = GuiLayout.TOOL_LEFT_2;
    private static final int PLACE_SLOT = GuiLayout.TOOL_LEFT_3;
    private static final int ROLLBACK_SLOT = GuiLayout.TOOL_RIGHT_1;
    private static final int MIDDLE = GuiLayout.contentSize() / 2;

    /** How far back it looks: a click leads to the next one, 0 is everything. */
    static final List<Duration> SPANS = List.of(Duration.ofHours(1), Duration.ofHours(6), Duration.ofDays(1), Duration.ofDays(3),
            Duration.ofDays(7), Duration.ofDays(28), Duration.ZERO);

    /** What drawing the page does about its entries. */
    private enum Reading {
        /** From the beginning. */
        ANEW,
        /** The next ones, on top of what is there. */
        ON,
        /** Not at all. */
        NOTHING
    }

    private final Desk desk;
    /** {@code null} for a place, and for a name only the log knows. */
    private final PlayerRef target;
    /** Whose changes, {@code null} for everybody's. */
    private final String who;
    private final List<String> names;
    private Area area;
    private Duration span;
    /** One kind, or {@code null} for all. */
    private ChangeKind kind;

    private Reading reading = Reading.ANEW;
    private ChangeReader reader;
    private final List<Change> changes = new ArrayList<>();
    private List<ChangeGroup> groups = List.of();
    private int page;

    private ChangesPage(Desk desk, PlayerRef target, String who, List<String> names, Area area, Duration span) {
        super(ID, desk.framework(), desk.messages());
        this.desk = desk;
        this.target = target;
        this.who = who;
        this.names = names;
        this.area = area;
        this.span = span;
    }

    /** What {@code target} did, everywhere. */
    public static ChangesPage of(Desk desk, Player viewer, PlayerRef target, Duration span) {
        return new ChangesPage(desk, target, target.name(), People.names(desk.platform(), viewer, target), null, span);
    }

    /**
     * What {@code name} did, everywhere: a player, something like {@code #tnt},
     * or somebody only the log remembers, because they were last here before
     * UniversalAdmin was.
     */
    public static void open(Desk desk, Player viewer, String name, Duration span, Consumer<GuiPage> opener) {
        if (!LogNames.valid(name)) {
            viewer.sendMessage(desk.prefixed("command.error.player-not-found", name));
            return;
        }
        if (LogNames.isCause(name)) {
            String cause = name.toLowerCase(Locale.ROOT);
            opener.accept(new ChangesPage(desk, null, cause, List.of(cause), null, span));
            return;
        }
        String locale = LocaleScope.current();
        People.find(desk.platform(), name).whenComplete((found, error) -> desk.platform().scheduler().runOnMainThread(() ->
                LocaleScope.run(locale, () -> {
                    if (viewer.isOnline()) {
                        Optional<PlayerRef> known = error == null ? found : Optional.empty();
                        opener.accept(known.map(player -> of(desk, viewer, player, span))
                                .orElseGet(() -> new ChangesPage(desk, null, name, List.of(name), null, span)));
                    }
                })));
    }

    /** What happened in {@code area}, whoever did it. */
    public static ChangesPage at(Desk desk, Area area, Duration span) {
        return new ChangesPage(desk, null, null, List.of(), area, span);
    }

    /** The shortest of the offered spans that covers {@code needed}. */
    public static Duration spanFor(Duration needed) {
        return SPANS.stream().filter(offered -> offered.compareTo(needed) >= 0).findFirst().orElse(Duration.ZERO);
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return viewer.hasPermission(CoreProtectPermissions.LOOKUP.value());
    }

    @Override
    protected Component title(Player viewer) {
        return who != null ? text("coreprotect.changes.title-of", who)
                : text("coreprotect.changes.title-at", Texts.number(area.x()), Texts.number(area.z()));
    }

    // --- Reading ---------------------------------------------------------------

    @Override
    protected void renderContent(GuiRenderContext context) {
        Player viewer = context.viewer();
        GuiView view = context.view();
        Reading now = reading;
        reading = Reading.ANEW; // whoever comes back or refreshes wants to see what is new
        if (!viewer.hasPermission(CoreProtectPermissions.LOOKUP.value())) {
            view.place(GuiLayout.contentSlot(MIDDLE), GuiItem.of(framework.icons().error(), text("error.no-permission")));
            return;
        }
        renderTools(view, viewer);
        if (now == Reading.NOTHING) {
            renderChanges(view, viewer);
            return;
        }
        if (now == Reading.ANEW) {
            reader = new ChangeReader(desk.log(), new Query(names, since(), area, kinds(viewer)), desk.setting(CoreProtectSettings.LOOKUP_ENTRIES));
            changes.clear();
        }
        view.place(GuiLayout.contentSlot(MIDDLE), GuiItem.of(framework.icons().loading(), text("gui.loading")));
        ChangeReader asked = reader;
        desk.<List<Change>>ask(viewer, asked::next, answer -> {
            if (view.isOpenFor(viewer)) {
                view.clearContentArea();
                show(view, viewer, answer);
            }
        });
    }

    private void show(GuiView view, Player viewer, LookupGate.Answer<List<Change>> answer) {
        switch (answer) {
            case LookupGate.Found<List<Change>>(List<Change> found) -> {
                changes.addAll(found);
                groups = ChangeGroups.of(changes);
                renderChanges(view, viewer);
            }
            default -> view.place(GuiLayout.contentSlot(MIDDLE), Answers.problem(desk, answer));
        }
    }

    private long since() {
        return span.isZero() ? 0 : desk.rollbacks().now() - span.toSeconds();
    }

    private Set<ChangeKind> kinds(Player viewer) {
        Set<ChangeKind> visible = visibleKinds(viewer);
        return kind != null && visible.contains(kind) ? Set.of(kind) : visible;
    }

    private static Set<ChangeKind> visibleKinds(Player viewer) {
        return ChangeKind.visible(viewer.hasPermission(CoreProtectPermissions.CONTAINERS.value()));
    }

    private void redraw(Player viewer, Reading how) {
        reading = how;
        open(viewer);
    }

    // --- Entries ---------------------------------------------------------------

    private void renderChanges(GuiView view, Player viewer) {
        Pagination<ChangeGroup> pages = new Pagination<>(groups, GuiLayout.contentSize(), page).clamped();
        page = pages.currentPage();
        if (groups.isEmpty()) {
            List<Component> hints = new ArrayList<>();
            if (who != null && target == null && !LogNames.isCause(who)) {
                hints.add(text("coreprotect.changes.empty-unknown", who));
            }
            hints.add(text("coreprotect.changes.empty-hint"));
            if (who != null && !LogNames.isCause(who) && desk.platform().services().get(Nicks.class).isPresent()) {
                hints.add(text("coreprotect.changes.empty-nick"));
            }
            view.place(GuiLayout.contentSlot(MIDDLE), GuiItem.of(framework.icons().empty(), text("coreprotect.changes.empty"), hints));
            return;
        }
        int slot = 0;
        for (ChangeGroup group : pages.currentPageItems()) {
            view.place(GuiLayout.contentSlot(slot++), entry(viewer, group), viewer);
        }
        if (pages.hasPrevious()) {
            view.place(GuiLayout.PREVIOUS_PAGE_SLOT, GuiButton.of(GuiItem.of(framework.icons().previousPage(), text("gui.previous-page")), click -> {
                page--;
                redraw(click.viewer(), Reading.NOTHING);
            }), viewer);
        }
        view.place(GuiLayout.PAGE_INDICATOR_SLOT, GuiItem.of(framework.icons().pageIndicator(),
                text(reader.hasMore() ? "coreprotect.changes.page-more" : "coreprotect.changes.page",
                        Texts.number(pages.displayPage()), Texts.number(pages.displayMaxPage())),
                List.of(text("coreprotect.changes.read", Texts.number(changes.size())))));
        if (pages.hasNext()) {
            view.place(GuiLayout.NEXT_PAGE_SLOT, GuiButton.of(GuiItem.of(framework.icons().nextPage(), text("gui.next-page")), click -> {
                page++;
                redraw(click.viewer(), Reading.NOTHING);
            }), viewer);
        } else if (reader.hasMore()) {
            view.place(GuiLayout.NEXT_PAGE_SLOT, GuiButton.of(GuiItem.of(framework.icons().nextPage(), text("coreprotect.changes.older"),
                    List.of(text("coreprotect.changes.older-hint"))), click -> {
                if (groups.size() % GuiLayout.contentSize() == 0) {
                    page++; // otherwise this page goes on with them
                }
                redraw(click.viewer(), Reading.ON);
            }), viewer);
        }
    }

    private GuiButton entry(Player viewer, ChangeGroup group) {
        Change newest = group.newest();
        List<Component> lore = new ArrayList<>();
        if (who == null) {
            lore.add(text("coreprotect.field.who", newest.who()));
        }
        lore.add(desk.texts().time(newest.time(), desk.rollbacks().now()));
        lore.add(desk.texts().place(newest));
        if (group.entries() > 1) {
            lore.add(text("coreprotect.field.entries", Texts.number(group.entries())));
        }
        if (group.undone() > 0) {
            lore.add(text(group.undone() == group.entries() ? "coreprotect.field.undone" : "coreprotect.field.undone-partly",
                    Texts.number(group.undone())));
        }
        boolean mayTeleport = viewer.hasPermission(CoreProtectPermissions.TELEPORT.value());
        if (mayTeleport) {
            lore.add(text("coreprotect.changes.click-teleport"));
        }
        lore.add(who != null ? text("coreprotect.changes.click-around") : text("coreprotect.changes.click-player", newest.who()));
        GuiItem item = GuiItem.of(Texts.icon(newest.what(), newest.kind()), text("coreprotect.entry." + newest.kind().key(),
                Texts.number(group.amount()), desk.texts().thing(newest.what(), newest.kind())), lore);
        return GuiButton.of(item, click -> {
            if (click.clickType() == GuiClickType.RIGHT || click.clickType() == GuiClickType.SHIFT_RIGHT) {
                if (who != null) {
                    click.open(at(desk, around(newest), span));
                } else {
                    open(desk, click.viewer(), newest.who(), span, page -> GuiActions.ifStillThere(click.viewer(), () -> click.open(page)).run());
                }
            } else if (mayTeleport) {
                teleport(click.viewer(), newest);
            }
        });
    }

    private Area around(Change change) {
        return new Area(change.world(), change.x(), change.y(), change.z(), desk.setting(CoreProtectSettings.LOOKUP_RADIUS));
    }

    private void teleport(Player viewer, Change change) {
        viewer.closeInventory();
        GuiActions.runAndReport(desk.platform().actionExecutor(), desk.platform().scheduler(), messages, viewer, CoreProtectActions.TELEPORT,
                new TeleportAction.Input(change.world(), change.x(), change.y(), change.z(), change.who()), null, () -> { });
    }

    // --- Tools -----------------------------------------------------------------

    private void renderTools(GuiView view, Player viewer) {
        view.place(KIND_SLOT, kindButton(viewer), viewer);
        view.place(TIME_SLOT, timeButton(), viewer);
        view.place(PLACE_SLOT, placeButton(), viewer);
        GuiItem item = GuiItem.of(Material.TNT, text("coreprotect.rollback.button"), List.of(
                who != null ? text("coreprotect.rollback.button-hint-of", who) : text("coreprotect.rollback.button-hint")));
        GuiButton button = new GuiButton(item, CoreProtectPermissions.ROLLBACK, click -> new RollbackForm(desk, Operation.ROLLBACK, click::open,
                () -> redraw(click.viewer(), Reading.NOTHING)).open(click.viewer(), who != null ? who : "", span, area));
        if (rollbackNeedsMore(viewer)) {
            button = new GuiButton(item.unavailable(text("coreprotect.rollback.needs-everybody")), CoreProtectPermissions.ROLLBACK, ignored -> { });
        }
        view.place(ROLLBACK_SLOT, target == null ? button
                : button.against(CoreProtectActions.ROLLBACK, ActionTarget.player(target.id(), People.recorded(target))), viewer);
    }

    /** For a cause, or a player only the log remembers, the form would refuse {@code viewer}. */
    boolean rollbackNeedsMore(Player viewer) {
        return who != null && target == null && !viewer.hasPermission(CoreProtectPermissions.ROLLBACK_EVERYBODY.value());
    }

    private GuiButton kindButton(Player viewer) {
        List<ChangeKind> kinds = new ArrayList<>();
        kinds.add(null);
        kinds.addAll(visibleKinds(viewer));
        List<Component> lines = new ArrayList<>();
        for (ChangeKind any : kinds) {
            lines.add(choice(text("coreprotect.kind." + (any == null ? "all" : any.key())), any == kind));
        }
        lines.add(text("coreprotect.changes.filter-hint"));
        return GuiButton.of(GuiItem.of(Material.HOPPER, text("coreprotect.changes.filter-kind"), lines), click -> {
            kind = next(kinds, kind, click);
            page = 0;
            redraw(click.viewer(), Reading.ANEW);
        });
    }

    private GuiButton timeButton() {
        List<Component> lines = new ArrayList<>();
        for (Duration any : SPANS) {
            lines.add(choice(any.isZero() ? text("coreprotect.changes.time-all")
                    : text("coreprotect.changes.time-last", DurationParser.format(any)), any.equals(span)));
        }
        lines.add(text("coreprotect.changes.filter-hint"));
        return GuiButton.of(GuiItem.of(Material.CLOCK, text("coreprotect.changes.filter-time"), lines), click -> {
            span = next(SPANS, span, click);
            page = 0;
            redraw(click.viewer(), Reading.ANEW);
        });
    }

    /** Everywhere, near the viewer, or anywhere else; a list without a player always needs a place. */
    private GuiButton placeButton() {
        List<Component> lines = new ArrayList<>();
        if (who != null) {
            lines.add(choice(text("coreprotect.changes.place-everywhere"), area == null));
        }
        if (area != null) {
            lines.add(choice(desk.texts().area(area), true));
        }
        lines.add(text(area == null || who == null ? "coreprotect.changes.place-hint-here" : "coreprotect.changes.place-hint-everywhere"));
        lines.add(text("coreprotect.changes.place-hint-other"));
        return GuiButton.of(GuiItem.of(Material.COMPASS, text("coreprotect.changes.filter-place"), lines), click -> {
            Player viewer = click.viewer();
            if (click.clickType() == GuiClickType.RIGHT || click.clickType() == GuiClickType.SHIFT_RIGHT) {
                new PlaceForm(desk).open(viewer, area, chosen -> move(viewer, chosen), () -> redraw(viewer, Reading.NOTHING));
                return;
            }
            move(viewer, area != null && who != null ? null : PlaceForm.around(viewer, desk.setting(CoreProtectSettings.LOOKUP_RADIUS)));
        });
    }

    private void move(Player viewer, Area chosen) {
        area = chosen;
        page = 0;
        redraw(viewer, Reading.ANEW);
    }

    private Component choice(Component label, boolean selected) {
        return text(selected ? "coreprotect.changes.filter-selected" : "coreprotect.changes.filter-other").append(label);
    }

    private static <T> T next(List<T> choices, T now, GuiClickContext click) {
        boolean backwards = click.clickType() == GuiClickType.RIGHT || click.clickType() == GuiClickType.SHIFT_RIGHT;
        return choices.get(Math.floorMod(Math.max(0, choices.indexOf(now)) + (backwards ? -1 : 1), choices.size()));
    }
}
