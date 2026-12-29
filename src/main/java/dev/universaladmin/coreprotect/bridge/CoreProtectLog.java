package dev.universaladmin.coreprotect.bridge;

import dev.universaladmin.coreprotect.log.Area;
import dev.universaladmin.coreprotect.log.BlockLog;
import dev.universaladmin.coreprotect.log.BlockLogException;
import dev.universaladmin.coreprotect.log.Change;
import dev.universaladmin.coreprotect.log.ChangeKind;
import dev.universaladmin.coreprotect.log.ChangeSource;
import dev.universaladmin.coreprotect.log.LogState;
import dev.universaladmin.coreprotect.log.Query;
import dev.universaladmin.coreprotect.rollback.Operation;
import dev.universaladmin.coreprotect.rollback.Selection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.coreprotect.CoreProtect;
import net.coreprotect.CoreProtectAPI;
import net.coreprotect.api.BlockAction;
import net.coreprotect.api.ContainerAction;
import net.coreprotect.api.EntityAction;
import net.coreprotect.api.LookupOptions;
import net.coreprotect.api.result.BlockResult;
import net.coreprotect.api.result.ContainerResult;
import net.coreprotect.api.result.EntityResult;
import net.coreprotect.api.result.ParseResult;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

/**
 * The block log of CoreProtect, through its public API and nothing else. The
 * API only knows "since so many seconds", and gives nothing back when the
 * database is busy; both are turned here into what {@link BlockLog} promises.
 */
final class CoreProtectLog implements BlockLog {

    /** Broken and placed blocks. What was in a container is not among what the API can roll back. */
    private static final List<Integer> BLOCKS = List.of(BlockAction.BREAK.id(), BlockAction.PLACE.id());

    /** Blocks with an inventory - everything else somebody can click is of no interest. */
    private static final List<Material> CONTAINERS = Arrays.stream(Material.values())
            .filter(material -> !material.name().startsWith("LEGACY_") && isContainer(material.name())).toList();

    private final Plugin plugin;
    private final CoreProtectAPI api;
    private final Supplier<LogState> state;
    private final SureAnswer sure;

    CoreProtectLog(Plugin plugin, Supplier<LogState> state) {
        this.plugin = plugin;
        this.api = ((CoreProtect) plugin).getAPI();
        this.state = state;
        this.sure = new SureAnswer(state, this::answers);
    }

    private static boolean isContainer(String name) {
        return switch (name) {
            case "CHEST", "TRAPPED_CHEST", "BARREL", "HOPPER", "DISPENSER", "DROPPER", "FURNACE", "BLAST_FURNACE", "SMOKER",
                    "BREWING_STAND", "CRAFTER", "CHISELED_BOOKSHELF", "DECORATED_POT", "JUKEBOX", "LECTERN" -> true;
            default -> name.endsWith("SHULKER_BOX") || name.endsWith("COPPER_CHEST") || name.endsWith("_SHELF");
        };
    }

    @Override
    public LogState state() {
        return state.get();
    }

    @Override
    public String version() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public List<Change> find(Query query, ChangeSource source, int offset, int limit) throws BlockLogException {
        LookupOptions.Builder options = LookupOptions.builder().users(query.names()).limit(offset, limit);
        if (query.since() > 0) {
            options.time(secondsSince(query.since()));
        }
        if (query.area() != null) {
            options.radius(middle(query.area()), query.area().radius());
        }
        List<Change> changes = new ArrayList<>();
        switch (source) {
            case BLOCKS -> {
                List<BlockAction> actions = new ArrayList<>();
                if (query.kinds().contains(ChangeKind.BROKEN)) {
                    actions.add(BlockAction.BREAK);
                }
                if (query.kinds().contains(ChangeKind.PLACED)) {
                    actions.add(BlockAction.PLACE);
                }
                for (BlockResult row : sure.to(() -> api.blockLookup(options.blockActions(actions).build()))) {
                    changes.add(block(row, row.getActionId() == BlockAction.BREAK.id() ? ChangeKind.BROKEN : ChangeKind.PLACED));
                }
            }
            case OPENED -> {
                for (BlockResult row : sure.to(() -> api.blockLookup(options.blockActions(List.of(BlockAction.INTERACTION))
                        .includeMaterials(CONTAINERS).build()))) {
                    changes.add(block(row, ChangeKind.OPENED));
                }
            }
            case ITEMS -> {
                List<ContainerAction> actions = new ArrayList<>();
                if (query.kinds().contains(ChangeKind.TAKEN)) {
                    actions.add(ContainerAction.REMOVE);
                }
                if (query.kinds().contains(ChangeKind.ADDED)) {
                    actions.add(ContainerAction.ADD);
                }
                for (ContainerResult row : sure.to(() -> api.containerLookup(options.containerActions(actions).build()))) {
                    changes.add(new Change(row.getTimestamp() / 1000, row.getPlayer(),
                            row.getActionId() == ContainerAction.REMOVE.id() ? ChangeKind.TAKEN : ChangeKind.ADDED,
                            name(row.getType()), row.getAmount(), row.worldName(), row.getX(), row.getY(), row.getZ(), row.isRolledBack()));
                }
            }
            case KILLS -> {
                for (EntityResult row : sure.to(() -> api.entityLookup(options.entityActions(List.of(EntityAction.KILL)).build()))) {
                    changes.add(new Change(row.getTimestamp() / 1000, row.getPlayer(), ChangeKind.KILLED, name(row.getEntityType()), 1,
                            row.worldName(), row.getX(), row.getY(), row.getZ(), row.isRolledBack()));
                }
            }
        }
        return changes;
    }

    private static Change block(BlockResult row, ChangeKind kind) {
        return new Change(row.getTimestamp() / 1000, row.getPlayer(), kind, name(row.getType()), 1, row.worldName(),
                row.getX(), row.getY(), row.getZ(), row.isRolledBack());
    }

    @Override
    public List<Change> blocksIn(Selection selection, int limit) throws BlockLogException {
        return blocks(selection, selection.names(), List.of(), limit);
    }

    @Override
    public List<Change> blocksByOthers(Selection selection, int limit) throws BlockLogException {
        return blocks(selection, List.of(), selection.names(), limit);
    }

    /** The same question a rollback asks, so the preview shows what it will find. */
    private List<Change> blocks(Selection selection, List<String> names, List<String> without, int limit) throws BlockLogException {
        List<Change> changes = new ArrayList<>();
        Location middle = middle(selection.area());
        for (String[] row : sure.to(() -> api.performPartialLookup(secondsSince(selection.since()), names, without, List.of(), List.of(),
                BLOCKS, selection.area().radius(), middle, 0, limit))) {
            ParseResult parsed = api.parseResult(row);
            Change change = new Change(parsed.getTimestamp() / 1000, parsed.getPlayer(),
                    parsed.getActionId() == BlockAction.BREAK.id() ? ChangeKind.BROKEN : ChangeKind.PLACED,
                    name(parsed.getType()), 1, parsed.worldName(), parsed.getX(), parsed.getY(), parsed.getZ(), parsed.isRolledBack(), state(parsed));
            if (selection.covers(change)) {
                changes.add(change);
            }
        }
        return changes;
    }

    @Override
    public Applied apply(Operation operation, Selection selection) throws BlockLogException {
        Location middle = middle(selection.area());
        int radius = selection.area().radius();
        int seconds = secondsSince(selection.since());
        List<String[]> rows = switch (operation) {
            case ROLLBACK -> api.performRollback(seconds, selection.names(), List.of(), List.of(), List.of(), BLOCKS, radius, middle);
            // One second more: if the clock moves on right now, the way back must not leave out the first entries.
            case RESTORE -> api.performRestore(seconds + 1, selection.names(), List.of(), List.of(), List.of(), BLOCKS, radius, middle);
        };
        if (rows == null) {
            return Applied.ABORTED;
        }
        return rows.isEmpty() ? Applied.NOT_STARTED : Applied.done(rows.size());
    }

    /** The API's "time" for everything from {@code since} on; what it counts from is a second before the first entry. */
    private static int secondsSince(long since) {
        return (int) Math.clamp(System.currentTimeMillis() / 1000 - since + 1, 1, Integer.MAX_VALUE);
    }

    private static Location middle(Area area) throws BlockLogException {
        World world = Bukkit.getWorld(area.world());
        if (world == null) {
            throw new BlockLogException(LogState.READY); // unloaded since somebody asked
        }
        return new Location(world, area.x(), area.y(), area.z());
    }

    /** The last entry about any block: a log that is in use has one. */
    private boolean answers() {
        List<BlockResult> last = api.blockLookup(LookupOptions.builder().limit(0, 1).build());
        return last != null && !last.isEmpty();
    }

    private static String state(ParseResult row) {
        Material type = row.getType();
        if (type == null || !Holders.stateMatters(type)) {
            return "";
        }
        try {
            return row.getBlockData().getAsString();
        } catch (IllegalArgumentException e) { // written by a version of the game that had other states
            return type.createBlockData().getAsString();
        }
    }

    static String name(Enum<?> type) {
        return type == null ? "" : type.name().toLowerCase(Locale.ROOT);
    }
}
