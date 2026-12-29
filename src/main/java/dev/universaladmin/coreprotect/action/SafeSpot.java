package dev.universaladmin.coreprotect.action;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Where somebody can stand near a block: a placed one is solid, and below a broken one there may be nothing at all. */
final class SafeSpot {

    /** How far to each side it looks. */
    private static final int REACH = 3;

    /** What it needs to know about the world. */
    interface Blocks {
        /** Whether there is room for a player's body, without anything that hurts. */
        boolean free(int x, int y, int z);

        /** Whether one can stand on it. */
        boolean solid(int x, int y, int z);

        int lowest();
    }

    record Spot(int x, int y, int z) {
    }

    private SafeSpot() {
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

    /** The nearest place with room, for somebody who can fly. */
    static Optional<Spot> nearInAir(Blocks blocks, int x, int y, int z) {
        for (Spot offset : offsets()) {
            Spot spot = new Spot(x + offset.x(), y + offset.y(), z + offset.z());
            if (blocks.free(spot.x(), spot.y(), spot.z()) && blocks.free(spot.x(), spot.y() + 1, spot.z())) {
                return Optional.of(spot);
            }
        }
        return Optional.empty();
    }

    private static boolean stands(Blocks blocks, Spot spot) {
        return blocks.free(spot.x(), spot.y(), spot.z()) && blocks.free(spot.x(), spot.y() + 1, spot.z())
                && blocks.solid(spot.x(), spot.y() - 1, spot.z());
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
