package dev.universaladmin.coreprotect.action;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.coreprotect.rollback.Operation;

/** The ids of this extension's actions. */
public final class CoreProtectActions {

    public static final ActionId ROLLBACK = ActionId.of("coreprotect", "rollback");
    public static final ActionId RESTORE = ActionId.of("coreprotect", "restore");
    public static final ActionId TELEPORT = ActionId.of("coreprotect", "teleport");

    private CoreProtectActions() {
    }

    public static ActionId of(Operation operation) {
        return operation == Operation.ROLLBACK ? ROLLBACK : RESTORE;
    }
}
