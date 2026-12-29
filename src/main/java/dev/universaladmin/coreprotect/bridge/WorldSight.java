package dev.universaladmin.coreprotect.bridge;

import dev.universaladmin.coreprotect.rollback.Preview;
import dev.universaladmin.coreprotect.rollback.RollbackService;
import dev.universaladmin.coreprotect.rollback.Site;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.Campfire;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.loot.Lootable;

/** Looks into the containers of loaded chunks, on the main thread; loads nothing for it. */
public final class WorldSight implements RollbackService.Sight {

    /** How long a preview waits for the main thread. */
    private static final long SECONDS = 10;

    private final TaskScheduler scheduler;
    private final Map<String, Boolean> holders = new ConcurrentHashMap<>();

    public WorldSight(TaskScheduler scheduler) {
        this.scheduler = scheduler;
    }

    @Override
    public Site look(String world, Set<Preview.Block> blocks, Set<String> kinds) {
        Set<String> containers = kinds.stream().filter(kind -> holders.computeIfAbsent(kind, WorldSight::holdsItems)).collect(Collectors.toSet());
        Map<Preview.Chunk, Set<Preview.Block>> byChunk = blocks.stream().collect(Collectors.groupingBy(Preview.Block::chunk, Collectors.toSet()));
        try {
            return scheduler.supplyOnMainThread(() -> look(Bukkit.getWorld(world), byChunk, containers)).get(SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            // Counts as not loaded, which is the careful answer.
        }
        return new Site(Set.of(), Map.of(), containers);
    }

    private static Site look(World world, Map<Preview.Chunk, Set<Preview.Block>> byChunk, Set<String> containers) {
        Set<Preview.Chunk> loaded = new HashSet<>();
        Map<Preview.Block, String> filled = new HashMap<>();
        byChunk.forEach((chunk, blocks) -> {
            if (world == null || !world.isChunkLoaded(chunk.x(), chunk.z())) {
                return;
            }
            loaded.add(chunk);
            for (BlockState state : world.getChunkAt(chunk.x(), chunk.z()).getTileEntities(
                    block -> blocks.contains(new Preview.Block(block.getX(), block.getY(), block.getZ())), false)) {
                if (holdsSomething(state)) {
                    filled.put(new Preview.Block(state.getX(), state.getY(), state.getZ()), state.getType().name().toLowerCase(Locale.ROOT));
                }
            }
        });
        return new Site(loaded, filled, containers);
    }

    /** Whether blocks of this kind can hold items - by what the server makes of them, so that new ones count from the start. */
    private static boolean holdsItems(String kind) {
        Material material = Material.matchMaterial(kind);
        if (material == null || !material.isBlock()) {
            return false;
        }
        BlockState state = material.createBlockData().createBlockState();
        return state instanceof InventoryHolder || state instanceof Campfire;
    }

    private static boolean holdsSomething(BlockState state) {
        if (state instanceof Campfire fire) {
            return IntStream.range(0, fire.getSize()).mapToObj(fire::getItem).anyMatch(item -> item != null && !item.isEmpty());
        }
        if (!(state instanceof InventoryHolder holder)) {
            return false;
        }
        // CoreProtect empties both halves of a double chest, also when only one of them vanishes.
        return holder.getInventory() instanceof DoubleChestInventory both
                ? holdsSomething(both.getLeftSide()) || holdsSomething(both.getRightSide()) : holdsSomething(holder.getInventory());
    }

    private static boolean holdsSomething(Inventory inventory) {
        // Treasure nobody has found yet is rolled as soon as somebody looks at it.
        return inventory.getHolder(false) instanceof Lootable treasure && treasure.getLootTable() != null || !inventory.isEmpty();
    }
}
