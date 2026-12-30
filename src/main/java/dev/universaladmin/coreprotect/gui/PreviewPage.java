package dev.universaladmin.coreprotect.gui;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.coreprotect.CoreProtectPermissions;
import dev.universaladmin.coreprotect.action.ChangeBlocksAction;
import dev.universaladmin.coreprotect.action.CoreProtectActions;
import dev.universaladmin.coreprotect.log.ChangeKind;
import dev.universaladmin.coreprotect.log.LookupGate;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.coreprotect.rollback.Preview;
import dev.universaladmin.coreprotect.rollback.RollbackRecord;
import dev.universaladmin.coreprotect.rollback.RollbackService;
import dev.universaladmin.coreprotect.rollback.Selection;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.status.Nicks;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** What a rollback or restore would do - the only way to start one. */
final class PreviewPage extends AbstractGuiPage {

    private static final GuiPageId ID = GuiPageId.of("coreprotect", "preview");
    private static final int MIDDLE = GuiLayout.contentSize() / 2;
    /** Kinds of blocks in a row; what is left over is counted in the last slot. */
    private static final int KINDS = 7;

    private final Desk desk;
    private final Operation operation;
    private final Selection selection;
    private final PlayerRef target;
    /** The entry of the history it takes back, 0 for none. */
    private final int wayBack;

    PreviewPage(Desk desk, Operation operation, Selection selection, PlayerRef target, int wayBack) {
        super(ID, desk.framework(), desk.messages());
        this.desk = desk;
        this.operation = operation;
        this.selection = selection;
        this.target = target;
        this.wayBack = wayBack;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return viewer.hasPermission(CoreProtectPermissions.ROLLBACK.value());
    }

    @Override
    protected Component title(Player viewer) {
        return text("coreprotect.preview.title." + operation.key());
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        Player viewer = context.viewer();
        GuiView view = context.view();
        if (!viewer.hasPermission(CoreProtectPermissions.ROLLBACK.value())) {
            view.place(GuiLayout.contentSlot(MIDDLE), GuiItem.of(framework.icons().error(), text("error.no-permission")));
            return;
        }
        view.place(GuiLayout.contentSlot(MIDDLE), GuiItem.of(framework.icons().loading(), text("coreprotect.preview.loading")));
        desk.<Preview>ask(viewer, cancelled -> desk.rollbacks().preview(operation, selection, wayBack), answer -> {
            if (!view.isOpenFor(viewer)) {
                return;
            }
            view.clearContentArea();
            if (answer instanceof LookupGate.Found<Preview>(Preview preview)) {
                show(view, viewer, preview.asShown());
            } else {
                view.place(GuiLayout.contentSlot(MIDDLE), Answers.problem(desk, answer));
            }
        });
    }

    private void show(GuiView view, Player viewer, Preview preview) {
        List<GuiButton> facts = new ArrayList<>();
        facts.add(GuiButton.display(GuiItem.of(Material.FILLED_MAP, text("coreprotect.preview.what", desk.texts().who(selection)), what(preview))));
        facts.add(GuiButton.display(GuiItem.of(Material.BRICKS, text("coreprotect.preview.blocks", count(preview, preview.blocks())), numbers(preview))));
        facts.add(GuiButton.display(GuiItem.of(Material.GRASS_BLOCK, text("coreprotect.preview.chunks", count(preview, preview.chunks())),
                preview.chunks() == 0 ? List.of() : List.of(chunks(preview)))));
        warnings(preview).forEach(line -> facts.add(GuiButton.display(
                GuiItem.glass(GuiGlass.ORANGE, text("coreprotect.preview.warning"), List.of(line)))));
        GuiRows.place(view, viewer, 0, 0, GuiGlass.LIGHT_BLUE, text("coreprotect.preview.row-facts"), facts);
        kinds(view, viewer, 1, GuiGlass.LIME, "coreprotect.preview.row-appearing", preview.appearing());
        kinds(view, viewer, 2, GuiGlass.RED, "coreprotect.preview.row-disappearing", preview.disappearing());

        if (wayBack == 0) {
            view.place(GuiRows.slot(3, 2), GuiButton.of(GuiItem.of(Material.ANVIL, text("coreprotect.preview.change"),
                    List.of(text("coreprotect.preview.change-hint"))), click -> new RollbackForm(desk, operation,
                            page -> page.open(click.viewer()), () -> open(click.viewer()))
                            .open(click.viewer(), target != null ? target.name() : selection.who(),
                                    selection.reach(desk.rollbacks().now()), selection.area())), viewer);
        }
        view.place(GuiRows.slot(3, 4), confirmButton(viewer, preview), viewer);
        view.place(GuiRows.slot(3, 6), GuiButton.of(GuiItem.of(Material.CHEST, text("coreprotect.preview.containers"),
                List.of(text("coreprotect.preview.containers-hint"), text("coreprotect.preview.containers-click"))),
                click -> offerContainers(click.viewer())), viewer);
    }

    // --- What it says ------------------------------------------------------------

    /** With a plus behind it if it stopped counting. */
    private static String count(Preview preview, int value) {
        return Texts.number(value) + (preview.tooMany() ? "+" : "");
    }

    private List<Component> what(Preview preview) {
        List<Component> lines = new ArrayList<>();
        lines.add(text("coreprotect.preview.since", Texts.ago(selection.since(), preview.madeAt()), Texts.date(selection.since())));
        lines.add(desk.texts().area(selection.area()));
        lines.add(text("coreprotect.preview.all-heights"));
        return lines;
    }

    List<Component> numbers(Preview preview) {
        List<Component> lines = new ArrayList<>();
        lines.add(text("coreprotect.preview.appearing", count(preview, preview.appearingBlocks())));
        lines.add(text("coreprotect.preview.disappearing", count(preview, preview.disappearingBlocks())));
        lines.add(text("coreprotect.preview.entries", count(preview, preview.entries())));
        if (preview.chunks() > 0) {
            lines.add(text("coreprotect.preview.heights", Texts.number(preview.lowest()), Texts.number(preview.highest())));
        }
        if (selection.everybody()) {
            lines.add(text("coreprotect.preview.people", Texts.number(preview.people())));
        }
        if (preview.alreadyDone() > 0) {
            lines.add(text((preview.blocks() == 0 ? "coreprotect.preview.done." : "coreprotect.preview.already.") + operation.key(),
                    Texts.number(preview.alreadyDone())));
        }
        return lines;
    }

    private Component chunks(Preview preview) {
        return preview.unloadedChunks() == 0 ? text("coreprotect.preview.all-loaded")
                : text("coreprotect.preview.unloaded", Texts.number(preview.unloadedChunks()), Texts.number(preview.unloadedBlocks()));
    }

    /** What speaks against it, or may surprise. */
    private List<Component> warnings(Preview preview) {
        List<Component> lines = new ArrayList<>();
        if (selection.everybody()) {
            lines.add(text("coreprotect.preview.warn-everybody"));
        }
        lines.addAll(losses(preview));
        if (preview.doneByOthers() > 0) {
            lines.add(text("coreprotect.preview.warn-earlier", Texts.number(preview.doneByOthers())));
        }
        return lines;
    }

    /** What no way back brings back. */
    private List<Component> losses(Preview preview) {
        List<Component> lines = new ArrayList<>();
        if (preview.costsOthers()) {
            lines.add(text(preview.losses().maybeMore() ? "coreprotect.preview.warn-others-more" : "coreprotect.preview.warn-others",
                    Texts.number(preview.changedByOthers())));
        }
        if (preview.contentsLost() > 0) {
            lines.add(text("coreprotect.preview.warn-contents", Texts.number(preview.contentsLost())));
        }
        if (preview.contentsMaybeLost() > 0) {
            lines.add(text("coreprotect.preview.warn-contents-unloaded", Texts.number(preview.contentsMaybeLost())));
        }
        return lines;
    }

    private void kinds(GuiView view, Player viewer, int row, GuiGlass glass, String label, Map<String, Integer> blocks) {
        List<GuiButton> tiles = new ArrayList<>();
        int left = blocks.size();
        int more = 0;
        for (Map.Entry<String, Integer> entry : blocks.entrySet()) {
            if (tiles.size() < KINDS || left == 1 && more == 0) {
                tiles.add(GuiButton.display(GuiItem.of(Texts.icon(entry.getKey(), ChangeKind.PLACED), text("coreprotect.preview.kind",
                        Texts.number(entry.getValue()), desk.texts().thing(entry.getKey(), ChangeKind.PLACED)))));
            } else {
                more += entry.getValue();
            }
            left--;
        }
        if (more > 0) {
            tiles.add(GuiButton.display(GuiItem.of(Material.PAPER,
                    text("coreprotect.preview.kinds-more", Texts.number(more), Texts.number(blocks.size() - KINDS)))));
        }
        GuiRows.place(view, viewer, row, 0, glass, text(label), tiles);
    }

    // --- Doing it ----------------------------------------------------------------

    /** The way back of a rollback for everybody can be looked at by those who may not do it. */
    boolean needsMore(Player viewer) {
        return (target == null || selection.aboutNoPlayer()) && !viewer.hasPermission(CoreProtectPermissions.ROLLBACK_EVERYBODY.value());
    }

    private GuiButton confirmButton(Player viewer, Preview preview) {
        GuiItem item = GuiItem.of(operation == Operation.ROLLBACK ? Material.TNT : Material.GOLDEN_APPLE,
                text("coreprotect.preview.confirm." + operation.key(), count(preview, preview.blocks())),
                List.of(text("coreprotect.preview.confirm-hint")));
        if (needsMore(viewer)) {
            return GuiButton.display(item.unavailable(text("coreprotect.rollback.needs-everybody")));
        }
        Optional<ValidationError> refused = desk.rollbacks().limits().check(preview, wayBack != 0, desk.rollbacks().now())
                .or(desk.rollbacks()::busy);
        if (refused.isPresent()) {
            ValidationError error = refused.get();
            return GuiButton.display(item.unavailable(text(error.messageKey().value(), error.messageArgs().toArray())));
        }
        GuiButton button = new GuiButton(item, CoreProtectPermissions.ROLLBACK, click -> confirm(click.viewer(), preview));
        return target == null ? button
                : button.against(CoreProtectActions.of(operation), ActionTarget.player(target.id(), People.recorded(target)));
    }

    /** The same numbers once more, on the button itself. */
    private void confirm(Player viewer, Preview preview) {
        List<Component> lines = new ArrayList<>();
        lines.add(text("coreprotect.preview.confirm-who", desk.texts().who(selection)));
        lines.addAll(what(preview));
        lines.addAll(numbers(preview));
        lines.add(text("coreprotect.preview.chunks", count(preview, preview.chunks())));
        lines.add(chunks(preview));
        lines.addAll(warnings(preview));
        lines.add(text("coreprotect.preview.no-containers"));
        lines.add(text("coreprotect.preview.way-back"));
        ConfirmationDialog.open(viewer, framework, messages, text("coreprotect.preview.title." + operation.key()), lines,
                ConfirmationDialog.DangerLevel.DANGEROUS, confirmed -> {
                    if (preview.losesSomething()) {
                        confirmLosses(confirmed.viewer(), preview);
                    } else {
                        run(confirmed.viewer(), preview, false);
                    }
                }, GuiClickContext::back);
    }

    /**
     * What others built, or what is in something, is at stake: a question of
     * its own, which a second click on the first one does not answer.
     */
    private void confirmLosses(Player viewer, Preview preview) {
        GuiForm.Builder form = GuiForm.builder(text(preview.costsOthers() ? "coreprotect.preview.others.title" : "coreprotect.preview.contents.title"));
        losses(preview).forEach(form::message);
        Component yes; // without the numbers above it: the game cuts off what is wider than the button
        if (!preview.costsContents()) {
            form.message(text("coreprotect.preview.others.no-way-back"));
            yes = text("coreprotect.preview.others.confirm");
        } else if (!preview.costsOthers()) {
            form.message(text("coreprotect.preview.contents.no-way-back"));
            yes = text("coreprotect.preview.contents.confirm");
        } else {
            form.message(text("coreprotect.preview.contents.no-way-back-both"));
            yes = text("coreprotect.preview.contents.confirm-both");
        }
        form.open(viewer, yes, text("gui.cancel"), answers -> run(viewer, preview, true), () -> open(viewer));
    }

    private void run(Player viewer, Preview preview, boolean withLosses) {
        PlayerRef recorded = target == null ? null : new PlayerRef(target.id(), People.recorded(target));
        CompletableFuture<ActionResult<RollbackRecord>> result = desk.platform().actionExecutor().execute(CoreProtectActions.of(operation),
                GuiActions.contextFor(viewer), new ChangeBlocksAction.Input(recorded, preview, wayBack, withLosses));
        // Shows that it runs, and then the way back.
        new HomePage(desk).open(viewer);
        Runnable lookAgain = GuiActions.ifStillThere(viewer, () -> open(viewer));
        result.exceptionally(ActionResult::internalError).thenAccept(outcome -> desk.platform().scheduler().runOnMainThread(() -> {
            if (!viewer.isOnline()) {
                return;
            }
            GuiActions.report(viewer, messages, outcome, null);
            if (outcome instanceof ActionResult.Failure<RollbackRecord> failure && RollbackService.OUTDATED.equals(failure.messageKey())) {
                lookAgain.run();
            }
        }));
    }

    /** What the API cannot do: the command that can, filled in, to look over and send. */
    private void offerContainers(Player viewer) {
        viewer.closeInventory();
        StringBuilder command = new StringBuilder("/co ").append(operation.key());
        if (!selection.everybody()) {
            // Who took back whose rollback may know more names than who reads this.
            command.append(" u:").append(viewer.hasPermission(Nicks.SEE_REAL_NAME.value()) ? String.join(",", selection.names()) : selection.who());
        }
        command.append(" t:").append(Math.max(1, selection.reach(desk.rollbacks().now()).toSeconds())).append('s')
                .append(" r:").append(selection.area().radius()).append(" a:container");
        viewer.sendMessage(desk.prefixed("coreprotect.preview.containers-command", selection.area().world(),
                Texts.number(selection.area().x()), Texts.number(selection.area().z()), command.toString()));
    }
}
