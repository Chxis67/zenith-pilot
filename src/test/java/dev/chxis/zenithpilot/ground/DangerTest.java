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

    /** Danger doesn't know them, so only the health tells, and that has to be looked at while a block is on its way too. */
    @Test void leavesBeforeAnEndermanTakesATotem() { assertEquals(0, fight(Ambush.Who.ENDERMAN, 1, Ambush.Gear.NETHERITE, 5).pops); }

    @Test void leavesBeforeGhastsTakeATotem() { assertEquals(0, fight(Ambush.Who.GHAST, 2, Ambush.Gear.NETHERITE, 5).pops); }

    /** They stay where they were while nobody is there, and the first two seconds after the login it doesn't look. */
    @Test void isNotKilledRightAfterALogin() {
        Ambush one = new Ambush(1, new Ambush.Fight(Ambush.Who.WITHER_SKELETON, 4, Ambush.Gear.PLAIN, 1, 2)).run();
        assertFalse(one.dead, "seed 1, tick " + one.tick + ", after " + one.outs + " logins");
        assertEquals(0, fight(Ambush.Who.WITHER_SKELETON, 4, Ambush.Gear.PLAIN, 1).deaths);
    }

    /** With the last totem in the hand and no enchantments. */
    @Test void losesNothingInAnyFight() {
        for (Ambush.Who who : Ambush.Who.values()) for (int many = 1; many <= 4; many += 3) {
            var s = Ambush.many(new Ambush.Fight(who, many, Ambush.Gear.PLAIN, 1, 2), RUNS / 3);
            assertEquals(0, s.deaths + s.pops, many + " " + who + ": " + s);
        }
        for (Brawl.Who who : Brawl.Who.values()) for (int many = 1; many <= 4; many += 3) {
            var s = Brawl.many(new Brawl.Fight(who, many, Brawl.Gear.PLAIN, 1, 2), RUNS / 3);
            assertEquals(0, s.deaths + s.pops, "with a sword, " + many + " " + who + ": " + s);
        }
    }

    /** What it did before was to log out for good because of one enderman, in every single fight. */
    @Test void winsAgainstWhatComesInTheNether() {
        for (var place : Brawl.Place.values()) for (var who : new Brawl.Who[]{Brawl.Who.ENDERMAN, Brawl.Who.WITHER_SKELETON, Brawl.Who.HOGLIN, Brawl.Who.ZOMBIE, Brawl.Who.CREEPER}) for (var gear : new Brawl.Gear[]{Brawl.Gear.NETHERITE, Brawl.Gear.PLAIN}) {
            var s = Brawl.many(new Brawl.Fight(who, 1, gear, 4, 2, place, Brawl.Tactic.FIGHTS), RUNS / 3);
            assertTrue(s.through + s.flew >= 0.95 * s.runs && s.deaths + s.fell + s.pops == 0, place + " " + who + " " + gear + ": " + s);
        }
    }

    /** With several on it at once it may have to leave, but nothing worse. */
    @Test void isNotPushedOffThePlatform() {
        for (var who : new Brawl.Who[]{Brawl.Who.ENDERMAN, Brawl.Who.WITHER_SKELETON, Brawl.Who.HOGLIN}) for (int many = 2; many <= 4; many++) {
            var s = Brawl.many(new Brawl.Fight(who, many, Brawl.Gear.NETHERITE, 4, 2, Brawl.Place.PLATFORM, Brawl.Tactic.FIGHTS), RUNS / 3);
            assertEquals(0, s.deaths + s.fell + s.pops, many + " " + who + ": " + s);
        }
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

    /** Blazes and wither skeletons live there. Nothing that grows in the nether is a whole floor of {@link Kind#BLOCK}. */
    @Test void doesNotLandOnAFortress() {
        assertFalse(search(new Bridge(true)).found().isEmpty(), "the land beside it is good");
        assertTrue(search(new Bridge(true)).found().stream().allMatch(c -> c.x() > 14), "chose " + search(new Bridge(true)).found().getFirst());
        assertEquals(0, search(new Bridge(false)).found().size());
    }

    /** Danger is asked first, so nothing it knows is near. Logging out keeps the fire, and each login costs more health. */
    @Test void eatsWhenOnlyTheFireHurts() {
        for (int health = 1; health <= 8; health++) {
            var body = new Care.Body(health, 0, 20, true, false, false, true, false);
            assertNotEquals(Care.Do.OUT, Care.nether(body, new Care.Carried(10, 4, 4, 0), 8, 1000, 0), "at " + health);
            assertNotEquals(Care.Do.OUT, Care.nether(body, new Care.Carried(10, 0, 0, 1), 8, 1000, 0), "a potion at " + health);
        }
    }

    /** The seas of the nether are wider than the 28 blocks it looks for a shore. Then something else has to get it out. */
    @Test void getsOutOfAWideSeaOfLava() {
        int stuck = 0;
        for (int wide : new int[]{20, 26, 32, 45, 60}) {
            Flat sea = new Flat() {
                @Override public Kind at(int x, int y, int z) { return Math.hypot(x, z) > wide ? y < 32 ? Kind.GROUND : Kind.AIR : y < 24 ? Kind.GROUND : y < 32 ? Kind.LAVA : Kind.AIR; }
            };
            World w = new World(sea, new java.util.Random(wide));
            w.stand(0.5, 31.5, 0.5);
            Swim swim = new Swim();
            int t = 0;
            // Five minutes, as long as an enchanted apple keeps the lava off. Someone who swims in it gets 0.04 blocks further each tick.
            for (; t < 6000 && Math.hypot(w.x, w.z) < wide - 1; t++) {
                Act a = swim.tick(w);
                double r = Math.toRadians(a.yaw());
                if (a.forward()) w.stand(w.x - Math.sin(r) * 0.04, 31.5, w.z + Math.cos(r) * 0.04);
            }
            System.out.println("a sea with the shore " + wide + " blocks away: " + (t < 6000 ? t / 20 + " s" : "still in it"));
            if (t == 6000) stuck = stuck == 0 ? wide : stuck;
        }
        assertEquals(0, stuck, "it only floats with the shore this far away");
    }
}
