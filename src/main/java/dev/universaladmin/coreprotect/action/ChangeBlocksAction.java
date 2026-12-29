package dev.universaladmin.coreprotect.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.audit.AuditPosition;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.coreprotect.CoreProtectPermissions;
import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.coreprotect.rollback.Preview;
import dev.universaladmin.coreprotect.rollback.RollbackRecord;
import dev.universaladmin.coreprotect.rollback.RollbackService;
import dev.universaladmin.coreprotect.rollback.Selection;
import dev.universaladmin.localization.MessageKey;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/** Does what a {@link Preview} showed: a rollback or a restore. Nothing changes the world without going through here. */
public final class ChangeBlocksAction implements Action<ChangeBlocksAction.Input, RollbackRecord> {

    /**
     * @param target     the player it is about, {@code null} for everybody or something that is not a player
     * @param preview    what was shown and confirmed
     * @param wayBack    the entry of the history this takes back, 0 for none
     * @param withLosses whether it was confirmed that what the preview says gets lost for good
     * @param entries    how many entries it changed, for the audit log: what it writes is made from this afterwards
     */
    public record Input(PlayerRef target, Preview preview, int wayBack, boolean withLosses, AtomicInteger entries) {

        public Input(PlayerRef target, Preview preview, int wayBack, boolean withLosses) {
            this(target, preview, wayBack, withLosses, new AtomicInteger(preview.entries()));
        }
    }

    private final Operation operation;
    private final RollbackService rollbacks;

    private ChangeBlocksAction(Operation operation, RollbackService rollbacks) {
        this.operation = operation;
        this.rollbacks = rollbacks;
    }

    public static ActionDefinition<Input, RollbackRecord> definition(Operation operation, RollbackService rollbacks, String module) {
        ChangeBlocksAction action = new ChangeBlocksAction(operation, rollbacks);
        return ActionDefinition.builder(action)
                .permission(CoreProtectPermissions.ROLLBACK)
                .module(module)
                .target(ChangeBlocksAction::target)
                .validator(action::validate)
                .auditFailures()
                .auditSummary(action::summary)
                .auditArgs(ChangeBlocksAction::auditArgs)
                .auditDetails(ChangeBlocksAction::auditDetails)
                .build();
    }

    @Override
    public ActionId id() {
        return CoreProtectActions.of(operation);
    }

    private Optional<ValidationError> validate(ActionContext context, Input input) {
        if (input.preview().operation() != operation) {
            return Optional.of(ValidationError.of(FailureReason.VALIDATION, "The preview is about a " + input.preview().operation()));
        }
        // Without a player nobody could be asked whether they may act against them.
        if ((input.target() == null || input.preview().selection().aboutNoPlayer())
                && !context.actor().hasPermission(CoreProtectPermissions.ROLLBACK_EVERYBODY)) {
            return Optional.of(ValidationError.of(FailureReason.NOT_PERMITTED, MessageKey.of("coreprotect.rollback.needs-player")));
        }
        Preview preview = input.preview();
        if (preview.losesSomething() && !input.withLosses()) {
            return Optional.of(preview.costsOthers()
                    ? ValidationError.of(FailureReason.VALIDATION, MessageKey.of("coreprotect.rollback.others"), preview.changedByOthers())
                    : ValidationError.of(FailureReason.VALIDATION, MessageKey.of("coreprotect.rollback.contents"),
                            preview.contentsLost() + preview.contentsMaybeLost()));
        }
        return rollbacks.limits().check(input.preview(), input.wayBack() != 0, rollbacks.now()).or(rollbacks::busy);
    }

    @Override
    public CompletableFuture<ActionResult<RollbackRecord>> execute(ActionContext context, Input input) {
        return rollbacks.run(input.preview(), input.wayBack(), context.actor().displayName()).thenApply(result -> switch (result) {
            case ActionResult.Success<RollbackRecord> done -> {
                input.entries().set(done.value().entries());
                yield ActionResult.success(done.value(), message(done.value()),
                        String.valueOf(done.value().entries()), done.value().selection().who(), String.valueOf(done.value().id()));
            }
            case ActionResult.Failure<RollbackRecord> failure -> failure;
        });
    }

    private static MessageKey message(RollbackRecord done) {
        return MessageKey.of("coreprotect.result." + done.operation().key() + (done.selection().everybody() ? "-everybody" : ""));
    }

    private static Optional<ActionTarget> target(Input input) {
        Selection selection = input.preview().selection();
        if (input.target() != null) {
            return Optional.of(ActionTarget.player(input.target().id(), input.target().name()));
        }
        String who = selection.everybody() ? "*" : selection.who();
        return Optional.of(ActionTarget.of("block-log", who, who));
    }

    private String summary(Input input) {
        Selection selection = input.preview().selection();
        Area area = selection.area();
        return (operation == Operation.ROLLBACK ? "Rolled back " : "Restored ") + input.entries() + " block changes"
                + (selection.everybody() ? " of everybody" : " of " + selection.who()) + " within " + area.radius() + " blocks of "
                + area.world() + " " + area.x() + " " + area.z();
    }

    private static List<?> auditArgs(Input input) {
        Preview preview = input.preview();
        return List.of(input.entries().get(), preview.area().radius(), preview.area().world() + " " + preview.area().x() + " " + preview.area().z(),
                DurationParser.format(preview.selection().reach(preview.madeAt())));
    }

    private static AuditDetails auditDetails(Input input, ActionResult<RollbackRecord> result) {
        Preview preview = input.preview();
        Area area = preview.area();
        Map<String, Object> numbers = new LinkedHashMap<>();
        numbers.put("radius", area.radius());
        numbers.put("since", preview.selection().since());
        numbers.put("previewed-entries", preview.entries());
        numbers.put("blocks-appearing", preview.appearingBlocks());
        numbers.put("blocks-disappearing", preview.disappearingBlocks());
        numbers.put("chunks", preview.chunks());
        if (preview.costsOthers()) {
            numbers.put("blocks-of-others", preview.changedByOthers());
        }
        if (preview.costsContents()) {
            numbers.put("contents-lost", preview.contentsLost());
            numbers.put("contents-maybe-lost", preview.contentsMaybeLost());
        }
        if (input.wayBack() != 0) {
            numbers.put("way-back-of", input.wayBack());
        }
        if (result instanceof ActionResult.Success<RollbackRecord> done) {
            numbers.put("changed-entries", done.value().entries());
            numbers.put("number", done.value().id());
        } else if (result instanceof ActionResult.Failure<RollbackRecord> stopped
                && (RollbackService.ABORTED.equals(stopped.messageKey()) || RollbackService.STOPPED.equals(stopped.messageKey()))) {
            numbers.put("number", stopped.messageArgs().getFirst());
        }
        return AuditDetails.builder().world(area.world()).position(new AuditPosition(area.x(), area.y(), area.z())).metadata(numbers).build();
    }
}
