package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Dangers that were found by trying to kill the account. */
class DangerTest {
    private static final int RUNS = 150 * Integer.getInteger("many", 1);

    private static Ambush.Sum fight(Ambush.Who who, int many, Ambush.Gear gear, int totems) {
        Ambush.Sum s = Ambush.many(new Ambush.Fight(who, many, gear, totems, 2), RUNS);
        System.out.println(many + " " + who + ", " + totems + " totems: " + s);
        return s;
    }

    /** They stay where they were while nobody is there, and the first two seconds after the login it doesn't look. */
    @Test void isNotKilledRightAfterALogin() {
        Ambush one = new Ambush(1, new Ambush.Fight(Ambush.Who.WITHER_SKELETON, 4, Ambush.Gear.PLAIN, 1, 2)).run();
        assertFalse(one.dead, "seed 1, tick " + one.tick + ", after " + one.outs + " logins");
        assertEquals(0, fight(Ambush.Who.WITHER_SKELETON, 4, Ambush.Gear.PLAIN, 1).deaths);
    }

    /** A bridge of nether bricks, 5 wide and flat, high over the lava, and land beside it that is just as high. */
    private static final class Bridge extends Flat {
        final boolean land;
        Bridge(boolean land) { this.land = land; }
        @Override public Kind at(int x, int y, int z) {
            if (Math.abs(x) <= 3 && y > 60 && y <= 85) return y > 82 ? Kind.BLOCK : z % 16 == 0 ? Kind.BLOCK : Kind.AIR;
            if (land && x > 14 && y <= 80) return Kind.GROUND;
            return y < 32 ? Kind.LAVA : y > 120 ? Kind.GROUND : Kind.AIR;
        }
    }

    private static NetherSites search(Blocks b) {
        NetherSites s = new NetherSites();
        for (int i = 0; i < 10_000 && s.rounds() == 0; i++) s.look(b, 0.5, 0.5, true);
        return s;
    }
}
