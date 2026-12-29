package dev.universaladmin.coreprotect;

import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.coreprotect.action.ChangeBlocksAction;
import dev.universaladmin.coreprotect.action.TeleportAction;
import dev.universaladmin.coreprotect.bridge.ReportPlaces;
import dev.universaladmin.coreprotect.gui.Desk;
import dev.universaladmin.coreprotect.gui.HomePage;
import dev.universaladmin.coreprotect.gui.ProfileEntry;
import dev.universaladmin.coreprotect.gui.ReportEntry;
import dev.universaladmin.coreprotect.gui.Texts;
import dev.universaladmin.coreprotect.log.BlockLog;
import dev.universaladmin.coreprotect.log.LookupGate;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.coreprotect.rollback.Preview;
import dev.universaladmin.coreprotect.rollback.RollbackHistory;
import dev.universaladmin.coreprotect.rollback.RollbackService;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.module.GuiIcon;
import dev.universaladmin.module.MenuGroup;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleContext;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.settings.SettingsService;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Everything UniversalAdmin CoreProtect adds while it is on: lookups from the
 * main menu, a player's profile and a report, previewed rollbacks and
 * restores, their settings and permissions, and the offer after a ban.
 */
final class CoreProtectModule implements Module {

    static final ModuleId ID = ModuleId.of("coreprotect", "coreprotect");

    /** How long a preview waits for the main thread to say which chunks are loaded. */
    private static final long CHUNKS_SECONDS = 10;

    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.builder(ID, "CoreProtect")
            .description("Who broke, placed, opened or took what - and rollbacks with a preview.")
            .icon(new GuiIcon("iron_pickaxe", "CoreProtect"))
            .menu(HomePage.ID, CoreProtectPermissions.LOOKUP)
            .menuOrder(26)
            .menuGroup(MenuGroup.PLAYERS)
            .color(GuiGlass.BROWN)
            .build();

    private final BlockLog log;
    /** One for as long as the plugin runs: a rollback goes on when the module is switched off. */
    private final RollbackHistory history;

    CoreProtectModule(BlockLog log, RollbackHistory history) {
        this.log = log;
        this.history = history;
    }

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public void onEnable(ModuleContext context) {
        UniversalAdmin platform = context.platform();
        CoreProtectSettings.all().forEach(context::registerSetting);
        CoreProtectPermissions.all().forEach(context::registerPermission);

        SettingsService settings = platform.settings();
        LookupGate gate = new LookupGate(() -> settings.get(CoreProtectSettings.LOOKUP_TIME_LIMIT), context.logger());
        context.resources().closeable(gate);
        RollbackService rollbacks = new RollbackService(log, () -> CoreProtectSettings.limits(settings), history,
                (world, chunks) -> loadedChunks(platform, world, chunks), () -> System.currentTimeMillis() / 1000, context.logger());
        context.resources().closeable(rollbacks);
        Desk desk = new Desk(platform, log, gate, rollbacks, new Texts(platform.messages()));

        String module = ID.key().name();
        for (Operation operation : Operation.values()) {
            context.registerAction(ChangeBlocksAction.definition(operation, rollbacks, module));
        }
        context.registerAction(TeleportAction.definition(platform.scheduler(), module));
        context.registerPage(new HomePage(desk));
        context.registerCommand(new BlocksCommand(desk));
        context.registerPlayerMenuEntry(new ProfileEntry(desk));
        context.registerPlayerMenuEntry(new ReportEntry(desk, new ReportPlaces(platform)));
        context.subscribeAudit(new BanFollowUp(platform));
        context.registerListener(new Leaving(platform, gate));
    }

    /** Which chunks are loaded - only the main thread knows; asked from a background thread. */
    private static Set<Preview.Chunk> loadedChunks(UniversalAdmin platform, String name, Set<Preview.Chunk> chunks) {
        try {
            return platform.scheduler().supplyOnMainThread(() -> {
                World world = Bukkit.getWorld(name);
                return world == null ? Set.<Preview.Chunk>of()
                        : chunks.stream().filter(chunk -> world.isChunkLoaded(chunk.x(), chunk.z())).collect(Collectors.toSet());
            }).get(CHUNKS_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Set.of();
        } catch (ExecutionException | TimeoutException e) {
            return Set.of(); // counts as not loaded, which is the careful answer
        }
    }

    /** A lookup nobody waits for any more is given up. */
    private record Leaving(UniversalAdmin platform, LookupGate gate) implements Listener {

        @EventHandler
        public void onClose(InventoryCloseEvent event) {
            if (GuiView.of(event.getInventory()).isEmpty()) {
                return;
            }
            UUID person = event.getPlayer().getUniqueId();
            // The next page may be on its way: only somebody without a menu has left.
            platform.scheduler().runOnMainThread(() -> {
                Player player = Bukkit.getPlayer(person);
                if (player == null || GuiView.of(player.getOpenInventory().getTopInventory()).isEmpty()) {
                    gate.cancel(person);
                }
            });
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            gate.cancel(event.getPlayer().getUniqueId());
        }
    }
}
