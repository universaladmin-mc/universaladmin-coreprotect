package dev.universaladmin.coreprotect.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.function.IntPredicate;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class SafeSpotTest {

    /** A world that is solid at the heights {@code solid} says and free everywhere else. */
    private static SafeSpot.Blocks world(IntPredicate solid) {
        return world(solid, Integer.MIN_VALUE);
    }

    /** ... and full of water below {@code sea}. */
    private static SafeSpot.Blocks world(IntPredicate solid, int sea) {
        return new SafeSpot.Blocks() {
            @Override
            public SafeSpot.Room room(int x, int y, int z) {
                return solid.test(y) ? SafeSpot.Room.NONE : y < sea ? SafeSpot.Room.WATER : SafeSpot.Room.FREE;
            }

            @Override
            public boolean solid(int x, int y, int z) {
                return solid.test(y);
            }

            @Override
            public int lowest() {
                return -64;
            }
        };
    }

    @Test
    void besideAPlacedBlockOneStandsOnIt() {
        assertEquals(Optional.of(new SafeSpot.Spot(5, 65, 5)), SafeSpot.near(world(y -> y <= 64), 5, 64, 5));
    }

    @Test
    void whereTheGroundIsGoneOneLandsBelow() {
        assertEquals(Optional.of(new SafeSpot.Spot(5, 21, 5)), SafeSpot.near(world(y -> y <= 20), 5, 64, 5));
    }

    @Test
    void overTheVoidThereIsNoPlaceButOneCanFlyThere() {
        SafeSpot.Blocks nothing = world(y -> false);
        assertEquals(Optional.empty(), SafeSpot.near(nothing, 5, 64, 5));
        assertEquals(Optional.of(new SafeSpot.Spot(5, 64, 5)), SafeSpot.nearInAir(nothing, 5, 64, 5));
    }

    @Test
    void theGroundOfTheSeaIsNoPlaceToStand() {
        SafeSpot.Blocks sea = world(y -> y <= 40, 62);
        assertEquals(Optional.empty(), SafeSpot.near(sea, 5, 45, 5));
        assertEquals(Optional.of(new SafeSpot.Spot(5, 45, 5)), SafeSpot.nearInAir(sea, 5, 45, 5), "but one can swim there");
        assertEquals(Optional.of(new SafeSpot.Spot(5, 62, 5)), SafeSpot.nearInAir(sea, 5, 60, 5), "better above it");
    }

    @Test
    void whatOneMayEndUpIn() {
        assertEquals(SafeSpot.Room.FREE, SafeSpot.room(Material.AIR, true, false));
        assertEquals(SafeSpot.Room.FREE, SafeSpot.room(Material.OAK_SIGN, true, false));
        assertEquals(SafeSpot.Room.WATER, SafeSpot.room(Material.OAK_SIGN, true, true));
        assertEquals(SafeSpot.Room.WATER, SafeSpot.room(Material.WATER, true, false));
        assertEquals(SafeSpot.Room.WATER, SafeSpot.room(Material.KELP_PLANT, true, false));
        assertEquals(SafeSpot.Room.NONE, SafeSpot.room(Material.STONE, false, false));
        for (Material harmful : List.of(Material.LAVA, Material.FIRE, Material.END_PORTAL, Material.NETHER_PORTAL, Material.END_GATEWAY)) {
            assertEquals(SafeSpot.Room.NONE, SafeSpot.room(harmful, true, false), harmful.name());
        }
    }

    @Test
    void nobodyEndsUpInsideTheGround() {
        assertTrue(SafeSpot.near(world(y -> true), 5, 64, 5).isEmpty());
        assertTrue(SafeSpot.nearInAir(world(y -> true), 5, 64, 5).isEmpty());
        // A gap one block high is not enough.
        assertTrue(SafeSpot.near(world(y -> y != 64), 5, 64, 5).isEmpty());
    }
}
