package dev.universaladmin.coreprotect.bridge;

import dev.universaladmin.coreprotect.rollback.Content;
import dev.universaladmin.coreprotect.rollback.Place;
import dev.universaladmin.coreprotect.rollback.Preview;
import dev.universaladmin.coreprotect.rollback.RollbackService;
import dev.universaladmin.coreprotect.rollback.Site;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Entity;

/** Looks into the things in loaded chunks, on the main thread; loads nothing for it. */
public final class WorldSight implements RollbackService.Sight {

    /** How long a preview waits for the main thread. */
    private static final long SECONDS = 10;

    private final TaskScheduler scheduler;

    public WorldSight(TaskScheduler scheduler) {
        this.scheduler = scheduler;
    }

    @Override
    public Site look(String world, Set<Place> places, Set<String> kinds) {
        Map<String, Content.Keeping> holders = new HashMap<>();
        for (String kind : kinds) {
            Material type = Material.matchMaterial(kind);
            if (type != null) {
                Holders.keeping(type).ifPresent(keeping -> holders.put(kind, keeping));
            }
        }
        Map<Preview.Chunk, Set<Place>> byChunk = places.stream().collect(Collectors.groupingBy(Place::chunk, Collectors.toSet()));
        try {
            return scheduler.supplyOnMainThread(() -> look(Bukkit.getWorld(world), byChunk, holders)).get(SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            // Counts as not loaded, which is the careful answer.
        }
        return new Site(Set.of(), Map.of(), Map.of(), holders);
    }

    private static Site look(World world, Map<Preview.Chunk, Set<Place>> byChunk, Map<String, Content.Keeping> holders) {
        Set<Preview.Chunk> loaded = new HashSet<>();
        Map<Place, Content> contents = new HashMap<>();
        Map<Place, Integer> there = new HashMap<>();
        byChunk.forEach((at, places) -> {
            if (world == null || !world.isChunkLoaded(at.x(), at.z())) {
                return;
            }
            Chunk chunk = world.getChunkAt(at.x(), at.z());
            boolean entities = places.stream().anyMatch(place -> place.layer() != Place.Layer.BLOCK);
            if (entities && !chunk.isEntitiesLoaded()) {
                return; // they come a moment later than the blocks
            }
            loaded.add(at);
            for (BlockState state : chunk.getTileEntities(
                    block -> places.contains(new Place(block.getX(), block.getY(), block.getZ(), Place.Layer.BLOCK)), false)) {
                Holders.in(state).ifPresent(content ->
                        contents.put(new Place(state.getX(), state.getY(), state.getZ(), Place.Layer.BLOCK), content));
            }
            for (Place place : places) {
                if (place.layer() == Place.Layer.BLOCK) {
                    Holders.inState(world.getBlockAt(place.x(), place.y(), place.z())).ifPresent(content -> contents.put(place, content));
                }
            }
            for (Entity entity : entities ? chunk.getEntities() : new Entity[0]) {
                Holders.place(entity).filter(places::contains).ifPresent(place -> {
                    there.merge(place, 1, Integer::sum);
                    Holders.on(entity, place).ifPresent(content -> contents.put(place, content));
                });
            }
        });
        return new Site(loaded, contents, there, holders);
    }
}
