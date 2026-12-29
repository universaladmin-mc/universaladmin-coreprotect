package dev.universaladmin.coreprotect.bridge;

import dev.universaladmin.coreprotect.log.BlockLog;
import dev.universaladmin.coreprotect.log.BlockLogException;
import dev.universaladmin.coreprotect.log.Change;
import dev.universaladmin.coreprotect.log.ChangeSource;
import dev.universaladmin.coreprotect.log.LogState;
import dev.universaladmin.coreprotect.log.Query;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.coreprotect.rollback.Selection;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * CoreProtect, if it is there. Names none of its classes itself, so it works
 * without them: {@link CoreProtectLog} is only touched once
 * {@link CoreProtectAccess} has found a version that has everything it uses.
 */
public final class InstalledBlockLog implements BlockLog {

    private static final String PLUGIN = "CoreProtect";

    @Override
    public LogState state() {
        Plugin plugin = plugin();
        return plugin == null ? LogState.MISSING : CoreProtectAccess.state(plugin);
    }

    @Override
    public String version() {
        Plugin plugin = plugin();
        return plugin == null ? "" : plugin.getPluginMeta().getVersion();
    }

    @Override
    public List<Change> find(Query query, ChangeSource source, int offset, int limit) throws BlockLogException {
        return log().find(query, source, offset, limit);
    }

    @Override
    public List<Change> blocksIn(Selection selection, int limit) throws BlockLogException {
        return log().blocksIn(selection, limit);
    }

    @Override
    public List<Change> blocksByOthers(Selection selection, int limit) throws BlockLogException {
        return log().blocksByOthers(selection, limit);
    }

    @Override
    public Applied apply(Operation operation, Selection selection) throws BlockLogException {
        return log().apply(operation, selection);
    }

    private BlockLog log() throws BlockLogException {
        LogState state = state();
        if (state != LogState.READY) {
            throw new BlockLogException(state);
        }
        return new CoreProtectLog(plugin(), this::state);
    }

    private static Plugin plugin() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin(PLUGIN);
        return plugin != null && plugin.isEnabled() ? plugin : null;
    }
}
