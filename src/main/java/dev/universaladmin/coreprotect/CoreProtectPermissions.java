package dev.universaladmin.coreprotect;

import dev.universaladmin.permission.PermissionDefault;
import dev.universaladmin.permission.PermissionDefinition;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;

/** Everything is for operators only until somebody gives it out - looking apart from changing. */
public final class CoreProtectPermissions {

    public static final PermissionNode LOOKUP = PermissionNode.of("universaladmin.coreprotect.lookup");
    public static final PermissionNode CONTAINERS = PermissionNode.of("universaladmin.coreprotect.containers");
    public static final PermissionNode TELEPORT = PermissionNode.of("universaladmin.coreprotect.teleport");
    public static final PermissionNode ROLLBACK = PermissionNode.of("universaladmin.coreprotect.rollback");
    public static final PermissionNode ROLLBACK_EVERYBODY = PermissionNode.of("universaladmin.coreprotect.rollback.everybody");

    private CoreProtectPermissions() {
    }

    static List<PermissionDefinition> all() {
        return List.of(
                new PermissionDefinition(LOOKUP, "See which blocks somebody broke or placed, what they killed, and what happened at a place", PermissionDefault.OP),
                new PermissionDefinition(CONTAINERS, "In these lookups, also see opened containers and what was taken out or put in", PermissionDefault.OP),
                new PermissionDefinition(TELEPORT, "Teleport to an entry of a lookup", PermissionDefault.OP),
                new PermissionDefinition(ROLLBACK, "Roll back and restore the blocks of one player", PermissionDefault.OP),
                new PermissionDefinition(ROLLBACK_EVERYBODY, "Roll back and restore an area without naming a player (needs the rollback permission too)", PermissionDefault.OP));
    }
}
