package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NetherSitesTest {
    /** Over a sea of lava: a bridge of nether bricks, 5 wide and flat, and land beside it that is lower. */
    private static final class Bridge extends Flat {
        final boolean land, worn;
        Bridge(boolean land, boolean worn) {
            this.land = land;
            this.worn = worn;
        }

        static boolean built(Cell c) { return Math.abs(c.x()) <= 2 && (c.y() == 84 || c.y() == 83 || c.y() > 60 && c.y() < 83 && Math.floorMod(c.z(), 16) == 0); }

        @Override public Kind at(int x, int y, int z) {
            // Some netherrack has grown into it, so by the floor alone it could be land.
            if (built(new Cell(x, y, z))) return worn && (x + z) % 2 == 0 ? Kind.GROUND : Kind.BLOCK;
            if (land && x > 20 && y < 70 || y > 120) return Kind.GROUND;
            return y < 32 ? Kind.LAVA : Kind.AIR;
        }
        @Override public int top(int x, int z) { return Math.max(Math.abs(x), Math.abs(z)) > 80 ? Integer.MIN_VALUE : 128; }
    }

    private static final NetherSites.Facts FACTS = new NetherSites.Facts() {
        @Override public boolean built(Cell c) { return Bridge.built(c); }
        @Override public boolean forest(Cell c) { return false; }
    };

    private static NetherSites search(Blocks b, NetherSites s, boolean frame) {
        for (int i = 0; i < 10_000 && s.rounds() == 0; i++) s.look(b, 0.5, 0.5, true, frame);
        assertTrue(s.rounds() > 0);
        return s;
    }

    @Test void notOnAFortress() {
        for (boolean frame : new boolean[]{true, false}) {
            assertTrue(search(new Bridge(true, true), new NetherSites(), frame).found().stream().anyMatch(c -> Math.abs(c.x()) <= 2), "the bridge would be good if it weren't one");
            assertTrue(search(new Bridge(false, false), new NetherSites(), frame).found().isEmpty(), "a whole floor of blocks is enough to know it");
            var beside = search(new Bridge(true, true), new NetherSites(FACTS), frame).found();
            assertFalse(beside.isEmpty());
            assertTrue(beside.stream().allMatch(c -> c.x() > 20 + 2), "" + beside);
            assertTrue(search(new Bridge(false, true), new NetherSites(FACTS), frame).found().isEmpty());
        }
    }

    /** Also not in the air beside one. */
    @Test void notInTheAirAtAFortress() {
        Flat bridge = new Flat() {
            @Override public Kind at(int x, int y, int z) { return y == 80 && Math.abs(x) <= 2 ? Kind.BLOCK : y < 32 ? Kind.LAVA : y > 125 ? Kind.GROUND : Kind.AIR; }
        };
        for (boolean knows : new boolean[]{false, true}) {
            var s = new SkySites(2);
            if (knows) s.built(c -> bridge.at(c) == Kind.BLOCK);
            for (int i = 0; i < 10_000 && s.rounds() == 0; i++) s.look(bridge, 0.5, 0.5);
            assertFalse(s.found().isEmpty());
            assertEquals(!knows, s.found().stream().anyMatch(c -> Math.abs(c.x()) <= 6), knows + ": " + s.found());
        }
    }

    @Test void ratherInAForest() {
        Flat flat = new Flat() {
            @Override public Kind at(int x, int y, int z) { return y < 64 || y > 120 ? Kind.GROUND : Kind.AIR; }
            @Override public int top(int x, int z) { return Math.max(Math.abs(x), Math.abs(z)) > 80 ? Integer.MIN_VALUE : 128; }
        };
        var s = search(flat, new NetherSites(new NetherSites.Facts() {
            @Override public boolean built(Cell c) { return false; }
            @Override public boolean forest(Cell c) { return c.x() < -10; }
        }), true);
        assertTrue(s.found().getFirst().x() < -10);
    }
}
