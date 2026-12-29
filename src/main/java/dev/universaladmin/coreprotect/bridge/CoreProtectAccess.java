package dev.universaladmin.coreprotect.bridge;

import dev.universaladmin.coreprotect.log.LogState;
import net.coreprotect.CoreProtect;
import net.coreprotect.CoreProtectAPI;
import org.bukkit.plugin.Plugin;

/** Whether the installed CoreProtect can be used - with nothing but what every version of its API has. */
final class CoreProtectAccess {

    /** CoreProtect 25.0: lookups of blocks, containers and kills by several names, time and area. */
    static final int REQUIRED_API = 13;

    private CoreProtectAccess() {
    }

    static LogState state(Plugin plugin) {
        try {
            if (!(plugin instanceof CoreProtect coreProtect)) {
                return LogState.MISSING; // something else under its name
            }
            CoreProtectAPI api = coreProtect.getAPI();
            if (api == null) {
                return LogState.MISSING;
            }
            if (api.APIVersion() < REQUIRED_API) {
                return LogState.TOO_OLD;
            }
            if (!api.isEnabled()) {
                return LogState.API_OFF;
            }
        } catch (LinkageError tooOld) {
            return LogState.TOO_OLD;
        }
        if (flag(plugin, "purgeRunning")) {
            return LogState.PURGING;
        }
        if (flag(plugin, "converterRunning") || flag(plugin, "migrationRunning")) {
            return LogState.CONVERTING;
        }
        return LogState.READY;
    }

    /**
     * The API answers with an empty list while the database is busy, as if
     * nothing had happened there. The only place that tells the two apart is
     * not part of the API, so nothing depends on it: without it, the answer
     * stays "nothing found".
     */
    private static boolean flag(Plugin plugin, String name) {
        try {
            return Class.forName("net.coreprotect.config.ConfigHandler", false, plugin.getClass().getClassLoader())
                    .getField(name).getBoolean(null);
        } catch (ReflectiveOperationException | LinkageError unknown) {
            return false;
        }
    }
}
