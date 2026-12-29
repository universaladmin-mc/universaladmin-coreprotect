package dev.universaladmin.coreprotect.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.function.IntPredicate;
import org.junit.jupiter.api.Test;

class SafeSpotTest {

    /** A world that is solid at the heights {@code solid} says and free everywhere else. */
    private static SafeSpot.Blocks world(IntPredicate solid) {
        return new SafeSpot.Blocks() {
            @Override
            public boolean free(int x, int y, int z) {
                return !solid.test(y);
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
    void nobodyEndsUpInsideTheGround() {
        assertTrue(SafeSpot.near(world(y -> true), 5, 64, 5).isEmpty());
        assertTrue(SafeSpot.nearInAir(world(y -> true), 5, 64, 5).isEmpty());
        // A gap one block high is not enough.
        assertTrue(SafeSpot.near(world(y -> y != 64), 5, 64, 5).isEmpty());
    }
}
