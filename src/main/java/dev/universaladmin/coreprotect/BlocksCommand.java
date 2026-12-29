package dev.universaladmin.coreprotect;

import dev.universaladmin.command.Arguments;
import dev.universaladmin.command.BaseAdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.coreprotect.gui.ChangesPage;
import dev.universaladmin.coreprotect.gui.Desk;
import dev.universaladmin.coreprotect.gui.HomePage;
import dev.universaladmin.coreprotect.gui.RollbackForm;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.coreprotect.rollback.RollbackRecord;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.permission.PermissionNode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/**
 * {@code /admin blocks}: what somebody did, or what happened here. Everything
 * is shown in the menu; a rollback starts with its form or the way back, never
 * with a command alone.
 */
final class BlocksCommand extends BaseAdminCommand {

    private static final String HERE = "here";
    private static final String ROLLBACK = "rollback";
    private static final String RESTORE = "restore";
    private static final String UNDO = "undo";

    private final Desk desk;

    BlocksCommand(Desk desk) {
        super("blocks", CoreProtectPermissions.LOOKUP, MessageKey.of("coreprotect.command.usage"), MessageKey.of("coreprotect.command.description"));
        this.desk = desk;
        playersOnly();
    }

    @Override
    public void execute(CommandInvocation invocation) {
        Player viewer = invocation.player().orElseThrow();
        if (invocation.argCount() == 0) {
            new HomePage(desk).open(viewer);
            return;
        }
        switch (invocation.args().getFirst().toLowerCase(Locale.ROOT)) {
            case HERE -> here(invocation, viewer);
            case ROLLBACK -> form(invocation, viewer, Operation.ROLLBACK);
            case RESTORE -> form(invocation, viewer, Operation.RESTORE);
            case UNDO -> undo(invocation, viewer);
            default -> span(invocation, 1).ifPresent(span ->
                    ChangesPage.open(desk, viewer, invocation.args().getFirst(), span, page -> page.open(viewer)));
        }
    }

    private void here(CommandInvocation invocation, Player viewer) {
        int radius = desk.setting(CoreProtectSettings.LOOKUP_RADIUS);
        if (invocation.argCount() > 1) {
            Optional<Integer> given = invocation.integer(1);
            if (given.isEmpty()) {
                return;
            }
            radius = given.get();
            if (radius < 1 || radius > CoreProtectSettings.WIDEST) {
                invocation.reply("coreprotect.command.radius", String.valueOf(CoreProtectSettings.WIDEST));
                return;
            }
        }
        Location at = viewer.getLocation();
        Area area = new Area(viewer.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ(), radius);
        span(invocation, 2).ifPresent(span -> ChangesPage.at(desk, area, span).open(viewer));
    }

    /** How far back, from the argument at {@code index}; a day without one. */
    private static Optional<Duration> span(CommandInvocation invocation, int index) {
        if (invocation.argCount() <= index) {
            return Optional.of(HomePage.FIRST_SPAN);
        }
        return invocation.duration(index);
    }

    private void form(CommandInvocation invocation, Player viewer, Operation operation) {
        if (refused(invocation, CoreProtectPermissions.ROLLBACK)) {
            return;
        }
        new RollbackForm(desk, operation, page -> page.open(viewer), () -> { })
                .open(viewer, invocation.arg(1).orElse(""), Duration.ZERO, null);
    }

    private void undo(CommandInvocation invocation, Player viewer) {
        if (refused(invocation, CoreProtectPermissions.ROLLBACK)) {
            return;
        }
        Integer id = null;
        if (invocation.argCount() > 1) {
            Optional<Integer> given = invocation.integer(1);
            if (given.isEmpty()) {
                return;
            }
            id = given.get();
        }
        Optional<RollbackRecord> entry = HomePage.undoable(desk, id);
        if (entry.isEmpty()) {
            invocation.reply("coreprotect.command.nothing-to-undo");
            return;
        }
        desk.rollbacks().history().stoppedOver(entry.get().id()).ifPresentOrElse(
                stopped -> invocation.reply("coreprotect.command.stopped-first", String.valueOf(stopped.id()), String.valueOf(entry.get().id())),
                () -> HomePage.undo(desk, viewer, entry.get(), page -> page.open(viewer)));
    }

    private static boolean refused(CommandInvocation invocation, PermissionNode permission) {
        if (invocation.hasPermission(permission)) {
            return false;
        }
        invocation.reply("error.no-permission");
        return true;
    }

    @Override
    public List<String> complete(CommandInvocation invocation) {
        String first = invocation.arg(0).orElse("").toLowerCase(Locale.ROOT);
        boolean rollback = invocation.hasPermission(CoreProtectPermissions.ROLLBACK);
        if (invocation.argCount() <= 1) {
            List<String> choices = new ArrayList<>(List.of(HERE));
            if (rollback) {
                choices.addAll(List.of(ROLLBACK, RESTORE, UNDO));
            }
            choices.addAll(Arguments.visiblePlayerNames(invocation.sender()));
            return Arguments.matching(choices, invocation.currentArg());
        }
        List<String> times = List.of("1h", "6h", "1d", "7d");
        if (invocation.argCount() == 2) {
            return Arguments.matching(switch (first) {
                case HERE -> List.of("5", "10", "25", "50");
                case ROLLBACK, RESTORE -> rollback ? Arguments.visiblePlayerNames(invocation.sender()) : List.of();
                case UNDO -> rollback ? desk.rollbacks().history().all().stream().filter(entry -> !entry.undone())
                        .map(entry -> String.valueOf(entry.id())).toList() : List.of();
                default -> times;
            }, invocation.currentArg());
        }
        return invocation.argCount() == 3 && first.equals(HERE) ? Arguments.matching(times, invocation.currentArg()) : List.of();
    }
}
