package dev.chxis.zenithpilot.ground;

import dev.chxis.zenithpilot.ground.Care.Body;
import dev.chxis.zenithpilot.ground.Care.Carried;
import dev.chxis.zenithpilot.ground.Care.Do;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class CareTest {
    private static final Carried ALL = new Carried(16, 6, 2, 2), NOTHING = new Carried(0, 0, 0, 0);
    private static final double FAR = Double.POSITIVE_INFINITY;

    private static Do choose(float health, float extra, int food, boolean hurting, Carried c) {
        return Care.choose(new Body(health, extra, food, false, false, false, hurting, false), c, 8, 1000);
    }

    @Test void choosesByDanger() {
        assertEquals(Do.NOTHING, choose(20, 0, 20, false, ALL));
        assertEquals(Do.FOOD, choose(20, 0, 15, false, ALL));
        assertEquals(Do.APPLE, choose(13, 0, 20, false, ALL));
        assertEquals(Do.NOTHING, choose(13, 4, 20, false, ALL), "one works already");
        assertEquals(Do.ENCHANTED, choose(9, 0, 20, true, ALL));
        assertEquals(Do.APPLE, choose(9, 0, 20, true, new Carried(5, 3, 0, 0)));
        assertEquals(Do.OUT, choose(7, 0, 20, true, ALL), "a meal takes longer than the next hits");
        assertEquals(Do.APPLE, choose(7, 0, 20, false, ALL), "nothing hits it, so a normal one is enough");
        assertEquals(Do.NOTHING, choose(7, 0, 20, false, new Carried(0, 0, 2, 0)));
        assertEquals(Do.NOTHING, choose(7, 0, 20, false, NOTHING));
    }

    @Test void notTwoApplesInARow() {
        assertEquals(Do.NOTHING, Care.choose(new Body(13, 0, 20, false, false, false, false, false), ALL, 8, 50));
    }

    @Test void fireAndLava() {
        assertEquals(Do.ENCHANTED, Care.choose(new Body(5, 0, 20, true, true, false, true, false), ALL, 8, 0), "never leaves in lava while something helps");
        assertEquals(Do.FIRE_POTION, Care.choose(new Body(5, 0, 20, true, true, false, true, false), new Carried(9, 9, 0, 1), 8, 0));
        assertEquals(Do.OUT, Care.choose(new Body(5, 0, 20, true, true, false, true, false), NOTHING, 8, 0));
        assertEquals(Do.FIRE_POTION, Care.choose(new Body(18, 0, 20, true, false, false, true, false), ALL, 8, 1000));
        assertEquals(Do.APPLE, Care.choose(new Body(18, 0, 20, true, false, false, true, false), new Carried(5, 5, 5, 0), 8, 1000));
        assertEquals(Do.NOTHING, Care.choose(new Body(18, 0, 20, true, false, false, true, true), ALL, 8, 1000));
        assertEquals(Do.FIRE_POTION, Care.before(new Body(20, 0, 20, false, false, false, false, false), ALL));
        assertEquals(Do.FOOD, Care.before(new Body(20, 0, 17, false, false, false, false, false), new Carried(5, 5, 5, 0)));
        assertEquals(Do.NOTHING, Care.before(new Body(20, 0, 20, false, false, false, false, false), new Carried(5, 5, 5, 0)), "never an enchanted one");
    }

    /** Whatever the state, what it chooses is there, and at low health with hits it never stays to eat. */
    @Test void neverChoosesWhatIsNotThere() {
        Random r = new Random(1);
        for (int i = 0; i < 100_000; i++) {
            Carried c = new Carried(r.nextInt(2), r.nextInt(2), r.nextInt(2), r.nextInt(2));
            Body b = new Body(r.nextInt(1, 21), r.nextInt(3) * 4, r.nextInt(21), r.nextInt(4) == 0, r.nextInt(6) == 0, r.nextInt(6) == 0, r.nextBoolean(), r.nextInt(4) == 0);
            Do what = Care.choose(b, c, 8, r.nextInt(300));
            switch (what) {
                case FOOD -> assertTrue(c.food() > 0);
                case APPLE -> assertTrue(c.apples() > 0);
                case ENCHANTED -> assertTrue(c.enchanted() > 0);
                case FIRE_POTION -> assertTrue(c.firePotions() > 0);
                default -> { }
            }
            if (b.health() + b.extra() <= 8 && b.hurting() && !b.inLava() && !b.falling()) assertEquals(!b.burning() || b.fireproof(), what == Do.OUT);
        }
    }

    @Test void staysFullInTheNether() {
        assertEquals(Do.FOOD, Care.nether(new Body(13, 0, 19, false, false, false, false, false), ALL, 8, 1000, 9999), "food first");
        assertEquals(Do.APPLE, Care.nether(new Body(13, 0, 20, false, false, false, false, false), ALL, 8, 1000, 9999), "that is too slow");
        assertEquals(Do.FOOD, Care.nether(new Body(17, 4, 19, false, false, false, false, false), ALL, 8, 1000, 9999));
        assertEquals(Do.FOOD, Care.nether(new Body(20, 0, 19, false, false, false, false, false), ALL, 8, 1000, 9999));
        assertEquals(Do.NOTHING, Care.nether(new Body(20, 0, 20, false, false, false, false, true), ALL, 8, 1000, 1200));
        assertEquals(Do.FIRE_POTION, Care.nether(new Body(20, 0, 20, false, false, false, false, true), ALL, 8, 1000, 1100));
        assertEquals(Do.NOTHING, Care.nether(new Body(20, 0, 20, false, false, false, false, false), new Carried(9, 9, 9, 0), 8, 1000, 0), "the apples are for lava");
        assertEquals(Do.ENCHANTED, Care.nether(new Body(18, 0, 20, true, true, false, true, false), ALL, 8, 0, 0));
    }

    @Test void leavingInLavaIsTheLastThing() {
        Body dying = new Body(4, 0, 20, true, true, false, true, false);
        assertTrue(Care.leavesInLava(dying, NOTHING, false));
        assertFalse(Care.leavesInLava(dying, NOTHING, true), "a totem brings fire resistance");
        assertFalse(Care.leavesInLava(dying, new Carried(0, 0, 0, 1), false));
        assertFalse(Care.leavesInLava(new Body(4, 0, 20, true, true, false, true, true), NOTHING, false), "the lava doesn't hurt it");
        assertFalse(Care.leavesInLava(new Body(12, 0, 20, true, true, false, true, false), NOTHING, false), "it swims first");
    }

    @Test void leavesInTime() {
        var fine = new Danger.Seen(FAR, FAR, FAR, 0, 3000, false, true);
        assertNull(Danger.check(fine, 100));
        assertNotNull(Danger.check(new Danger.Seen(9, FAR, FAR, 0, 3000, false, true), 1));
        for (boolean back : new boolean[]{false, true}) {
            var out = Danger.check(new Danger.Seen(FAR, FAR, FAR, 39, false, false, 0, 3000, false, false), 1, back ? Danger.Stay.BACK : Danger.Stay.NEW);
            assertEquals("a wither is near", out.why(), "also after it has come back");
            assertTrue(out.mob() && out.minutes() > 0);
        }
        assertNotNull(Danger.check(new Danger.Seen(FAR, FAR, FAR, 60, false, false, 0, 3000, false, false), 1), "in sight");
        assertNull(Danger.check(new Danger.Seen(FAR, FAR, FAR, 60, false, false, 0, 3000, false, false), 1, Danger.Stay.BACK), "it gets away from that one");
        assertNotNull(Danger.check(new Danger.Seen(FAR, FAR, FAR, 39, false, false, 0, 3000, false, true).monsters(), 0), "before the world is there");
        assertNotNull(Danger.check(new Danger.Seen(FAR, 19, FAR, 0, 3000, false, true), 1));
        assertNotNull(Danger.check(new Danger.Seen(FAR, FAR, FAR, 1300, 3000, false, true), 1));
        assertEquals(0, Danger.check(fine, 13_000).minutes());
        var dark = Danger.check(new Danger.Seen(FAR, FAR, FAR, 0, 13_000, false, true), 1);
        assertTrue(Site.day(13_000 + dark.minutes() * 1200L, false), "back by day");
        assertNull(Danger.check(new Danger.Seen(FAR, FAR, FAR, 0, 13_000, false, false), 1), "no day in the Nether");
    }

    @Test void fewRockets() {
        assertFalse(Ascent.highEnough(60, 1.5, 2, false));
        assertFalse(Ascent.highEnough(120, 1.5, 3, true));
        assertTrue(Ascent.highEnough(120, 0.3, 4, false));
        assertTrue(Ascent.highEnough(60, 0.3, 6, false), "never more than that");
    }

    @Test void upAgainWhenTheGroundIsClose() {
        var land = new Flat();
        assertFalse(Ascent.tooLow(land, 0, 164, 0, 0, 1), "high enough");
        assertTrue(Ascent.tooLow(land, 0, 100, 0, 0, 1), "cut in a take-off");
        land.set(0, 89, 60, Kind.GROUND);
        assertTrue(Ascent.tooLow(land, 0, 130, 0, 0, 1), "a hill in the way");
        assertFalse(Ascent.tooLow(land, 0, 130, 0, 0, -1), "a hill behind it");
        assertFalse(Ascent.tooLow(land, 500, 70, 0, 0, 1), "nothing is known there");
    }

    private static Body burning(float health, float extra, int food, float fire) { return new Body(health, extra, food, true, false, false, true, false, fire); }

    /** It once burned for 15 seconds and ate only carrots, with 64 of them in the bag. */
    @Test void enchantedWhenTheFireTakesTooMuch() {
        Carried only = new Carried(64, 0, 64, 0), last = new Carried(64, 0, 1, 0), both = new Carried(64, 9, 9, 0), all = new Carried(64, 9, 9, 1), none = new Carried(64, 0, 0, 0);
        assertEquals(Do.ENCHANTED, Care.nether(burning(20, 0, 15, 15), only, 8, 1000, 0), "just out of lava");
        assertEquals(Do.ENCHANTED, Care.nether(burning(20, 0, 15, 15), last, 8, 1000, 0), "also the last one");
        assertEquals(Do.ENCHANTED, Care.nether(burning(17, 0, 20, 8), both, 8, 5, 0), "right after another one that did nothing against it");
        assertEquals(Do.ENCHANTED, Care.choose(burning(9, 0, 20, 1), only, 8, 1000));
        assertEquals(Do.ENCHANTED, Care.nether(burning(7, 0, 15, 1), only, 8, 5, 0));
        assertEquals(Do.FIRE_POTION, Care.nether(burning(17, 0, 20, 8), all, 8, 1000, 0));
        assertEquals(Do.FOOD, Care.nether(burning(19, 0, 15, 8), only, 8, 1000, 0), "the fire is out before it matters");
        assertEquals(Do.APPLE, Care.nether(burning(19, 0, 15, 8), both, 8, 1000, 0));
        assertEquals(Do.FOOD, Care.nether(burning(16, 4, 15, 8), only, 8, 1000, 0), "the golden hearts go first");
        assertEquals(Do.FOOD, Care.nether(burning(17, 0, 15, 8), none, 8, 1000, 0));
        assertEquals(Do.FOOD, Care.nether(new Body(12, 4, 15, true, false, false, false, true, 15), only, 8, 1000, 9999), "one still protects it");
    }

    @Test void countsHowLongItBurns() {
        Fire fire = new Fire();
        fire.tick(false, false, false);
        assertEquals(0, fire.takes());
        fire.tick(true, false, false);
        for (int i = 0; i < 10; i++) fire.tick(false, false, false);
        assertEquals(14.5, fire.takes(), 0.01, "the news that it burns comes later");
        for (int i = 0; i < 90; i++) fire.tick(false, false, true);
        assertEquals(10, fire.takes(), 0.01);
        for (int i = 0; i < 30; i++) fire.tick(false, false, false);
        assertEquals(0, fire.takes(), "out, as in water");
        for (int i = 0; i < 50; i++) fire.tick(false, true, true);
        assertEquals(8, fire.takes(), 0.01, "it stands in one");
        for (int i = 0; i < 60; i++) fire.tick(false, false, true);
        assertEquals(5, fire.takes(), 0.01);
        for (int i = 0; i < 101; i++) fire.tick(false, false, true);
        assertEquals(8, fire.takes(), 0.1, "something lit it again");
    }

    /** Someone who only has enchanted ones. */
    @Test void enchantedInsteadOfNormal() {
        Body hurt = new Body(12, 0, 20, false, false, false, false, false), low = new Body(8, 0, 20, false, false, false, false, false), hungry = new Body(12, 0, 16, false, false, false, false, false);
        Carried only = new Carried(9, 0, 64, 0), two = new Carried(9, 0, 2, 0), both = new Carried(9, 3, 64, 0);
        assertEquals(Do.NOTHING, Care.nether(hurt, only, 8, 1000, 0), "it heals by itself");
        assertEquals(Do.APPLE, Care.nether(hurt, both, 8, 1000, 0));
        assertEquals(Do.ENCHANTED, Care.nether(low, only, 8, 1000, 0));
        assertEquals(Do.APPLE, Care.nether(low, both, 8, 1000, 0));
        assertEquals(Do.NOTHING, Care.nether(low, two, 8, 1000, 0), "kept for lava");
        assertEquals(Do.NOTHING, Care.nether(low, only, 8, 5, 0), "not one after the other");
        assertEquals(Do.FOOD, Care.nether(hungry, only, 8, 1000, 0), "food first");
        assertEquals(Do.NOTHING, Care.nether(new Body(19, 0, 20, false, false, false, false, false), only, 8, 1000, 0));
        assertEquals(Do.NOTHING, Care.before(hurt, only));
        assertEquals(Do.ENCHANTED, Care.before(low, only));
        assertEquals(Do.ENCHANTED, Care.nether(new Body(18, 0, 10, false, true, false, true, false), two, 8, 1000, 0), "in lava at once");
    }
}
