package dev.universaladmin.coreprotect.action;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.bukkit.Material;

/** Where somebody can stand near a block: a placed one is solid, and below a broken one there may be nothing at all. */
final class SafeSpot {

    /** How far to each side it looks. */
    private static final int REACH = 3;

    /** What it needs to know about the world. */
    interface Blocks {
        Room room(int x, int y, int z);

        /** Whether one can stand on it. */
        boolean solid(int x, int y, int z);

        int lowest();
    }

    /** Whether a player's body can be somewhere. */
    enum Room {
        FREE,
        /** There is room, but no air. */
        WATER,
        /** There is none, or something that hurts or takes one somewhere else. */
        NONE
    }

    record Spot(int x, int y, int z) {
    }

    private static final Set<Material> HARMFUL = Set.of(Material.LAVA, Material.FIRE, Material.SOUL_FIRE, Material.POWDER_SNOW,
            Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE, Material.NETHER_PORTAL, Material.END_PORTAL, Material.END_GATEWAY);
    /** Always full of water, without saying so. */
    private static final Set<Material> UNDER_WATER = Set.of(Material.WATER, Material.BUBBLE_COLUMN, Material.SEAGRASS, Material.TALL_SEAGRASS,
            Material.KELP, Material.KELP_PLANT);

    private SafeSpot() {
    }

    /** What a block of {@code type} means for whoever is to be in it. */
    static Room room(Material type, boolean passable, boolean waterlogged) {
        if (!passable || HARMFUL.contains(type)) {
            return Room.NONE;
        }
        return waterlogged || UNDER_WATER.contains(type) ? Room.WATER : Room.FREE;
    }

    /** The nearest place with ground below it; next to the block, or down where one would fall to. */
    static Optional<Spot> near(Blocks blocks, int x, int y, int z) {
        for (Spot offset : offsets()) {
            Spot spot = new Spot(x + offset.x(), y + offset.y(), z + offset.z());
            if (stands(blocks, spot)) {
                return Optional.of(spot);
            }
        }
        for (int below = y - REACH - 1; below > blocks.lowest(); below--) {
            Spot spot = new Spot(x, below, z);
            if (stands(blocks, spot)) {
                return Optional.of(spot);
            }
        }
        return Optional.empty();
    }

    /** The nearest place with room, for somebody who can fly; in the water only if there is no other. */
    static Optional<Spot> nearInAir(Blocks blocks, int x, int y, int z) {
        for (Room worst : List.of(Room.FREE, Room.WATER)) {
            for (Spot offset : offsets()) {
                Spot spot = new Spot(x + offset.x(), y + offset.y(), z + offset.z());
                if (fits(blocks, spot, worst)) {
                    return Optional.of(spot);
                }
            }
        }
        return Optional.empty();
    }

    private static boolean stands(Blocks blocks, Spot spot) {
        return fits(blocks, spot, Room.FREE) && blocks.solid(spot.x(), spot.y() - 1, spot.z());
    }

    private static boolean fits(Blocks blocks, Spot spot, Room worst) {
        return blocks.room(spot.x(), spot.y(), spot.z()).compareTo(worst) <= 0
                && blocks.room(spot.x(), spot.y() + 1, spot.z()).compareTo(worst) <= 0;
    }

    /** The surroundings, nearest first. */
    private static List<Spot> offsets() {
        List<Spot> offsets = new ArrayList<>();
        for (int x = -REACH; x <= REACH; x++) {
            for (int y = -REACH; y <= REACH; y++) {
                for (int z = -REACH; z <= REACH; z++) {
                    offsets.add(new Spot(x, y, z));
                }
            }
        }
        offsets.sort(Comparator.comparingInt(spot -> spot.x() * spot.x() + spot.y() * spot.y() + spot.z() * spot.z()));
        return offsets;
    }
}
