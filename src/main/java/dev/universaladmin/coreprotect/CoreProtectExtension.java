package dev.universaladmin.coreprotect;

import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.core.UniversalAdminProvider;
import dev.universaladmin.coreprotect.bridge.InstalledBlockLog;
import dev.universaladmin.coreprotect.log.LogState;
import dev.universaladmin.coreprotect.rollback.RollbackHistory;
import dev.universaladmin.coreprotect.rollback.YamlRollbackStore;
import dev.universaladmin.localization.MessageBundles;
import java.util.Optional;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * UniversalAdmin CoreProtect: registers {@link CoreProtectModule} with
 * UniversalAdmin. Needs UniversalAdmin 2.4 or newer (API 2.4), and
 * CoreProtect 25 or newer to have something to show - without it the menus
 * stay and say what is missing.
 */
public final class CoreProtectExtension extends JavaPlugin {

    private static final String REQUIRED_API = "2.4";

    @Override
    public void onEnable() {
        Optional<UniversalAdmin> universalAdmin = UniversalAdminProvider.find();
        if (universalAdmin.isEmpty()) {
            getLogger().severe("UniversalAdmin is not running - UniversalAdminCoreProtect needs it and disables itself.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (!ApiVersion.atLeast(REQUIRED_API)) {
            getLogger().severe("UniversalAdminCoreProtect needs UniversalAdmin 2.4 or newer - please update it (/admin update), "
                    + "then restart the server.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        MessageBundles.register(this, universalAdmin.get().messages(), "en_US", "de_DE");
        InstalledBlockLog log = new InstalledBlockLog();
        universalAdmin.get().extensions().register(this,
                new CoreProtectModule(log, new RollbackHistory(new YamlRollbackStore(getDataPath().resolve("rollbacks.yml"), getLogger()))));
        universalAdmin.get().extensions().updatesFrom(this, "universaladmin-mc/universaladmin-coreprotect", "universaladmin-coreprotect-");
        // Once everything has started: CoreProtect may come after us.
        getServer().getScheduler().runTask(this, () -> report(log));
    }

    private void report(InstalledBlockLog log) {
        LogState state = log.state();
        switch (state) {
            case MISSING -> getLogger().warning("CoreProtect is not installed or did not start - there is nothing to look up or roll back.");
            case TOO_OLD -> getLogger().warning("CoreProtect " + log.version() + " is too old, version 25.0 or newer is needed - please update it.");
            case API_OFF -> getLogger().warning("CoreProtect does not let other plugins use it - set \"api-enabled: true\" in "
                    + "plugins/CoreProtect/config.yml, then run /co reload.");
            default -> { }
        }
    }
}
