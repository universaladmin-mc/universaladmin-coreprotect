package dev.universaladmin.coreprotect.log;

/**
 * A square around a block, from the bottom of the world to its top - the only
 * shape the block log can look up or roll back.
 *
 * @param y only where the middle is, e.g. to teleport there
 */
public record Area(String world, int x, int y, int z, int radius) {

    public Area {
        if (radius < 1) {
            throw new IllegalArgumentException("An area needs a radius of at least 1, was " + radius);
        }
    }

    public Area withRadius(int newRadius) {
        return new Area(world, x, y, z, newRadius);
    }

    public boolean contains(Change change) {
        return change.world().equals(world)
                && Math.abs((long) change.x() - x) <= radius && Math.abs((long) change.z() - z) <= radius;
    }
}
