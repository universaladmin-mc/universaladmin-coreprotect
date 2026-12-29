package dev.universaladmin.coreprotect.action;

import static dev.universaladmin.coreprotect.MemoryLog.change;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.coreprotect.CoreProtectPermissions;
import dev.universaladmin.coreprotect.MemoryLog;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.BlockLog;
import dev.universaladmin.coreprotect.log.ChangeKind;
import dev.universaladmin.coreprotect.rollback.Limits;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.coreprotect.rollback.Place;
import dev.universaladmin.coreprotect.rollback.Preview;
import dev.universaladmin.coreprotect.rollback.RollbackHistory;
import dev.universaladmin.coreprotect.rollback.RollbackRecord;
import dev.universaladmin.coreprotect.rollback.RollbackService;
import dev.universaladmin.coreprotect.rollback.Selection;
import dev.universaladmin.permission.PermissionNode;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** What is refused before anything happens, whoever asks for it and however. */
class ChangeBlocksActionTest {

    private static final PlayerRef GRIEFER = new PlayerRef(UUID.randomUUID(), "Griefer");
    private static final Area AREA = new Area("world", 0, 64, 0, 20);

    private long now = 2000;
    private final MemoryLog log = new MemoryLog().with(change(1500, "Griefer", ChangeKind.BROKEN, "stone", 1, 64, 0),
            change(1500, "#tnt", ChangeKind.BROKEN, "stone", 2, 64, 0));
    private final RollbackService rollbacks = new RollbackService(log, () -> new Limits(Duration.ofDays(1), 50, 5),
            new RollbackHistory(new RollbackHistory.Store() {
                @Override
                public List<RollbackRecord> load() {
                    return List.of();
                }

                @Override
                public void save(List<RollbackRecord> records) {
                }
            }), log::look, () -> now, () -> false, Logger.getAnonymousLogger());
    private final ActionDefinition<ChangeBlocksAction.Input, RollbackRecord> action =
            ChangeBlocksAction.definition(Operation.ROLLBACK, rollbacks, "coreprotect");

    @AfterEach
    void close() {
        rollbacks.close();
    }

    private String validate(Set<PermissionNode> permissions, PlayerRef target, Preview preview) {
        return validate(permissions, target, preview, false);
    }

    private String validate(Set<PermissionNode> permissions, PlayerRef target, Preview preview, boolean overOthers) {
        ActionContext context = new ActionContext(Actor.player(UUID.randomUUID(), "Nick", permissions::contains), Source.GUI);
        return action.validator().validate(context, new ChangeBlocksAction.Input(target, preview, 0, overOthers))
                .map(error -> error.messageKey() == null ? "wrong" : error.messageKey().value()).orElse("allowed");
    }

    private Preview preview(Operation operation, String... names) throws Exception {
        return rollbacks.preview(operation, new Selection(List.of(names), 1000, AREA), 0);
    }

    @Test
    void withoutAPlayerItNeedsAPermissionOfItsOwn() throws Exception {
        Set<PermissionNode> normal = Set.of(CoreProtectPermissions.ROLLBACK);
        Set<PermissionNode> everybody = Set.of(CoreProtectPermissions.ROLLBACK, CoreProtectPermissions.ROLLBACK_EVERYBODY);
        assertEquals("allowed", validate(normal, GRIEFER, preview(Operation.ROLLBACK, "Griefer")));
        assertEquals("coreprotect.rollback.needs-player", validate(normal, null, preview(Operation.ROLLBACK)));
        assertEquals("coreprotect.rollback.needs-player", validate(normal, null, preview(Operation.ROLLBACK, "#tnt")));
        // A player as a pretext for what is about everybody.
        assertEquals("coreprotect.rollback.needs-player", validate(normal, GRIEFER, preview(Operation.ROLLBACK)));
        assertEquals("coreprotect.rollback.needs-player", validate(normal, null, preview(Operation.ROLLBACK, "Griefer")));
        assertEquals("allowed", validate(everybody, null, preview(Operation.ROLLBACK)));
        assertEquals("allowed", validate(everybody, null, preview(Operation.ROLLBACK, "#tnt")));
    }

    @Test
    void onlyWhatWasPreviewedIsDone() throws Exception {
        Set<PermissionNode> normal = Set.of(CoreProtectPermissions.ROLLBACK);
        assertEquals("wrong", validate(normal, GRIEFER, preview(Operation.RESTORE, "Griefer")));
        Preview preview = preview(Operation.ROLLBACK, "Griefer");
        now += 601;
        assertEquals("coreprotect.rollback.preview-old", validate(normal, GRIEFER, preview));
    }

    @Test
    void whatOthersLoseIsAQuestionOfItsOwn() throws Exception {
        Set<PermissionNode> normal = Set.of(CoreProtectPermissions.ROLLBACK);
        log.with(change(1600, "Owner", ChangeKind.PLACED, "bricks", 1, 64, 0));
        Preview preview = preview(Operation.ROLLBACK, "Griefer");
        assertEquals("coreprotect.rollback.others", validate(normal, GRIEFER, preview, false));
        assertEquals("allowed", validate(normal, GRIEFER, preview, true));
    }

    @Test
    void whatIsInContainersIsAQuestionOfItsOwnToo() throws Exception {
        Set<PermissionNode> normal = Set.of(CoreProtectPermissions.ROLLBACK);
        log.with(change(1600, "Griefer", ChangeKind.PLACED, "chest", 3, 64, 0));
        assertEquals("allowed", validate(normal, GRIEFER, preview(Operation.ROLLBACK, "Griefer"), false));
        log.filled = Map.of(new Place(3, 64, 0, Place.Layer.BLOCK), "chest");
        Preview preview = preview(Operation.ROLLBACK, "Griefer");
        assertEquals("coreprotect.rollback.contents", validate(normal, GRIEFER, preview, false));
        assertEquals("allowed", validate(normal, GRIEFER, preview, true));
    }

    @Test
    void theAuditLogGetsWhatWasReallyChanged() throws Exception {
        ChangeBlocksAction.Input input = new ChangeBlocksAction.Input(GRIEFER, preview(Operation.ROLLBACK, "Griefer"), 0, false);
        log.whileApplying = () -> log.with(change(1900, "Griefer", ChangeKind.BROKEN, "stone", 3, 64, 0)); // right in between
        ActionContext context = new ActionContext(Actor.player(UUID.randomUUID(), "Nick", permission -> true), Source.GUI);
        assertInstanceOf(ActionResult.Success.class, action.action().execute(context, input).get(10, TimeUnit.SECONDS));
        assertEquals("Rolled back 2 block changes of Griefer within 20 blocks of world 0 0", action.auditSummary().apply(input));
        assertEquals(2, action.auditArgs().apply(input).getFirst());
    }

    @Test
    void theAuditLogHasTheNumberOfOneThatStopped() throws Exception {
        ChangeBlocksAction.Input input = new ChangeBlocksAction.Input(GRIEFER, preview(Operation.ROLLBACK, "Griefer"), 0, false);
        log.applied = BlockLog.Applied.ABORTED;
        ActionContext context = new ActionContext(Actor.player(UUID.randomUUID(), "Nick", permission -> true), Source.GUI);
        ActionResult<RollbackRecord> stopped = action.action().execute(context, input).get(10, TimeUnit.SECONDS);
        assertEquals("1", action.auditDetails().apply(input, stopped).metadata().get("number"));
    }

    @Test
    void theAuditLogKnowsWhomAndHowMuch() throws Exception {
        ChangeBlocksAction.Input input = new ChangeBlocksAction.Input(GRIEFER, preview(Operation.ROLLBACK, "Griefer"), 0, false);
        assertEquals(ActionTarget.player(GRIEFER.id(), "Griefer"), action.targetExtractor().apply(input).orElseThrow());
        assertEquals("Rolled back 1 block changes of Griefer within 20 blocks of world 0 0", action.auditSummary().apply(input));
        assertEquals(List.of(1, 20, "world 0 0", "16m 40s"), action.auditArgs().apply(input));
    }
}
