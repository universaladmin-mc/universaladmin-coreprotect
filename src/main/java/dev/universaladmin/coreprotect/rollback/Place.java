package dev.universaladmin.coreprotect.rollback;

import dev.universaladmin.coreprotect.log.Change;
import java.util.Optional;

/**
 * One place in the world of a selection. The block log also has things in it
 * that are no blocks: an armor stand on a carpet and the carpet are in the same
 * spot, and neither is in the way of the other.
 */
public record Place(int x, int y, int z, Layer layer) {

    public enum Layer {
        BLOCK, STAND, HANGING, CRYSTAL;

        static Layer of(String kind) {
            return switch (kind) {
                case "armor_stand" -> STAND;
                case "item_frame", "glow_item_frame", "painting" -> HANGING;
                case "end_crystal" -> CRYSTAL;
                default -> BLOCK;
            };
        }
    }

    static Place of(Change change) {
        return new Place(change.x(), change.y(), change.z(), Layer.of(change.what()));
    }

    /**
     * Where the other half of a door, a bed or a tall plant is. The log has
     * only one of the two, but CoreProtect sets both, over whatever is there.
     */
    static Optional<Place> otherHalf(Change change) {
        String state = change.state();
        int x = change.x();
        int y = change.y();
        int z = change.z();
        if (state.contains("half=lower")) {
            return Optional.of(new Place(x, y + 1, z, Layer.BLOCK));
        }
        if (state.contains("half=upper")) {
            return Optional.of(new Place(x, y - 1, z, Layer.BLOCK));
        }
        if (!state.contains("part=foot")) {
            return Optional.empty(); // the head of a bed is set without its foot
        }
        return Optional.of(state.contains("facing=north") ? new Place(x, y, z - 1, Layer.BLOCK)
                : state.contains("facing=south") ? new Place(x, y, z + 1, Layer.BLOCK)
                : state.contains("facing=west") ? new Place(x - 1, y, z, Layer.BLOCK)
                : new Place(x + 1, y, z, Layer.BLOCK));
    }

    /** The block in the same spot. */
    Place asBlock() {
        return layer == Layer.BLOCK ? this : new Place(x, y, z, Layer.BLOCK);
    }

    public Preview.Chunk chunk() {
        return new Preview.Chunk(x >> 4, z >> 4);
    }
}
