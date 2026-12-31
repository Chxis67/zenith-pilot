package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class FightTest {
    private final Flat flat = new Flat();
    private final World w = new World(flat, new Random(1));
    private final List<Integer> hits = new ArrayList<>();

    private static Fight.Foe foe(double x, double z) { return new Fight.Foe(5, Fight.Type.HARD, x, 64, z, 0.7, 2.4); }

    private void fight(int ticks, Fight.Foe f) {
        w.struck = i -> hits.add(w.tick);
        w.stand(0.5, 64, 0.5);
        Fight fight = new Fight();
        for (int i = 0; i < ticks; i++) if (fight.wants(w, List.of(f))) w.run(fight.tick(w, List.of(f), List.of()));
        else w.run(Act.still(w));
    }

    @Test void waitsForTheFullForce() {
        fight(100, foe(0.5, 3));
        assertTrue(hits.size() >= 6, "" + hits);
        for (int i = 1; i < hits.size(); i++) assertTrue(hits.get(i) - hits.get(i - 1) >= 13, "" + hits);
    }

    @Test void doesNotReachFurtherThanTheGameAllows() {
        fight(60, foe(0.5, 0.5 + 0.35 + 3.05));
        assertEquals(List.of(), hits);
    }

    @Test void doesNotHitThroughABlock() {
        for (int x = -3; x <= 3; x++) for (int y = 64; y < 67; y++) flat.set(x, y, 2, Kind.BLOCK);
        fight(60, foe(0.5, 3.4));
        assertEquals(List.of(), hits);
    }

    /** A creeper beside the portal blew up without one hit, because the side of the portal was in front of its middle. */
    @Test void hitsThePartThatItCanSee() {
        for (int y = 64; y < 67; y++) flat.set(1, y, 1, Kind.OBSIDIAN);
        fight(60, foe(1.5, 2.9));
        assertTrue(hits.size() >= 3, "" + hits);
    }

    /** The game's rule: a sword hits the others too only when whoever swings it stands on the ground. It once held back until it was at 4 health. */
    @Test void hitsFromAJumpWhenACalmOneStandsBesideIt() { besideIt(1.8, 3); }

    /** With lag that one was closer than it looked, and got angry. */
    @Test void hitsFromAJumpAlsoWhenItStandsALittleFurtherAway() { besideIt(2.9, 5.1); }

    /** The hit gets there a little later than it is sent. On its way down the server had it on the ground by then, and the sword hit a friend too. */
    @Test void doesNotHitOnTheWayDownWhenAFriendStandsBesideIt() {
        w.stand(0.5, 64, 0.5);
        int[] up = {0};
        w.struck = i -> { hits.add(w.tick); assertTrue(up[0] <= 3, "hit after " + up[0] + " ticks in the air"); };
        Fight fight = new Fight();
        for (int i = 0; i < 200; i++) {
            up[0] = w.onGround() ? 0 : up[0] + 1;
            // The first jumps come too early, because what it fights isn't there yet.
            var f = foe(0.5, i < 50 && up[0] > 0 && up[0] < 5 ? 9 : 3);
            w.run(fight.wants(w, List.of(f)) ? fight.tick(w, List.of(f), List.of(foe(1.8, 3))) : Act.still(w));
        }
        assertFalse(hits.isEmpty());
    }

    private void besideIt(double x, double z) {
        w.stand(0.5, 64, 0.5);
        w.struck = i -> { hits.add(w.tick); assertFalse(w.onGround); };
        Fight fight = new Fight();
        var f = foe(0.5, 3);
        for (int i = 0; i < 200; i++) if (fight.wants(w, List.of(f))) w.run(fight.tick(w, List.of(f), List.of(foe(x, z))));
        else w.run(Act.still(w));
        assertTrue(hits.size() >= 6, "" + hits);
    }

    /** Beside the portal, in line with it, nothing of it can be seen. */
    @Test void stepsAwayFromACreeperItCannotHit() {
        for (int z = -1; z <= 1; z++) for (int y = 64; y < 67; y++) flat.set(2, y, z, Kind.OBSIDIAN);
        fight(40, creeper(5, 3.4, 0.5));
        assertEquals(List.of(), hits);
        assertTrue(w.x < -1, "it stands at " + w.x);
    }

    /** Someone comes out in one, and that is where they come first. */
    @Test void hitsAndStepsAwayFromInsideAPortal() {
        for (int y = 64; y < 67; y++) {
            flat.set(0, y, 0, Kind.PORTAL);
            flat.set(1, y, 0, Kind.PORTAL);
            flat.set(2, y, 0, Kind.OBSIDIAN);
            flat.set(-1, y, 0, Kind.OBSIDIAN);
        }
        fight(40, creeper(5, 2.9, 1.5));
        assertFalse(hits.isEmpty(), "past the other half of the portal");
        hits.clear();
        fight(40, creeper(5, 3.4, 0.5));
        assertEquals(List.of(), hits);
        assertTrue(Math.hypot(w.x - 3.4, w.z - 0.5) > 4, "it stands at " + w.x + " " + w.z);
    }

    @Test void doesNotTurnItsBackOnACreeper() {
        w.stand(0.5, 64, 0.5);
        Fight fight = new Fight();
        for (int i = 0; i < 300; i++) {
            assertTrue(fight.wants(w, List.of(creeper(5, 0.5, 5))), "tick " + i);
            w.run(fight.tick(w, List.of(creeper(5, 0.5, 5)), List.of()));
        }
    }

    /** One that can't get to it would keep it from its work forever. */
    @Test void goesOnWorkingWhenItCantHitThem() {
        w.stand(0.5, 64, 0.5);
        Fight fight = new Fight();
        int fights = 0;
        for (int i = 0; i < 1000; i++) {
            boolean f = fight.wants(w, List.of(foe(0.5, 7)));
            if (f) fights++;
            w.run(f ? fight.tick(w, List.of(foe(0.5, 7)), List.of()) : Act.still(w));
        }
        assertTrue(fights > 300 && fights < 700, fights + " of 1000 ticks");
    }

    /** So many that it would use totems, or hardly ever win. */
    @Test void leavesTooMany() {
        w.stand(0.5, 64, 0.5);
        int[] most = {1, 2, 2, 5, 1, 3, 1, 0};
        for (var t : Fight.Type.values()) for (int n = 1; n <= 6; n++) {
            var all = new ArrayList<Fight.Foe>();
            for (int i = 0; i < n; i++) all.add(new Fight.Foe(i, t, 0.5, 64, 3, 0.6, 1.9));
            assertEquals(n <= most[t.ordinal()], Fight.able(w, all), n + " " + t);
        }
        assertFalse(Fight.able(w, List.of(foe(0.5, 3), new Fight.Foe(6, Fight.Type.CREEPER, 3, 64, 0.5, 0.6, 1.7))), "a creeper goes off meanwhile");
    }

    /** Hoglins do that. Seen from up there, every side was an edge, and it logged out next to a monster it could have fought. */
    @Test void goesOnWhenItIsThrownIntoTheAir() {
        w.stand(0.5, 68, 0.5);
        w.onGround = false;
        assertTrue(Fight.able(w, List.of(foe(0.5, 3))));
        for (int x = -9; x < 10; x++) for (int z = 2; z < 9; z++) flat.set(x, 63, z, Kind.LAVA);
        assertFalse(Fight.able(w, List.of(foe(0.5, -2))), "but it comes down beside the lava");
    }

    @Test void countsThoseThatHitHard() {
        w.stand(0.5, 64, 0.5);
        for (var t : Fight.Type.values()) {
            var one = new Fight.Foe(5, t, 0.5, 64, 3, 0.7, 2.4);
            // One enderman without an apple took it down to 3 health on a real server, and once a totem.
            assertEquals(t == Fight.Type.ENDERMAN || t == Fight.Type.PIGLIN ? 2 : t == Fight.Type.BRUTE ? 3 : t == Fight.Type.HARD || t == Fight.Type.CROSSBOW ? 1 : 0, Fight.hard(w, List.of(one)), t.name());
        }
        assertEquals(2, Fight.hard(w, List.of(foe(0.5, 17), foe(3, 0.5))));
        assertEquals(1, Fight.hard(w, List.of(foe(0.5, 30), foe(3, 0.5))), "one is far away");
    }

    /** There are only enchanted ones, and few of them. One monster at full health gets none. */
    @Test void keepsTheEnchantedApplesForAnEmergency() {
        for (float health = 20; health > 8; health--) {
            assertEquals(health <= 10, eats(health, true, 0, 0) == Care.Do.ENCHANTED, "zombies at " + health);
            assertEquals(health <= 14, eats(health, false, 1, 0) == Care.Do.ENCHANTED, "before a hard one at " + health);
            assertEquals(health <= 10, eats(health, true, 1, 0) == Care.Do.ENCHANTED, "in the fight with it at " + health);
            assertEquals(Care.Do.ENCHANTED, eats(health, true, 2, 0), "two hard ones at " + health);
        }
        assertEquals(Care.Do.APPLE, eats(20, false, 1, 5), "a normal one may be eaten before");
        assertEquals(Care.Do.NOTHING, eats(20, false, 0, 5));
    }

    private static Care.Do eats(float health, boolean hurting, int hard, int apples) {
        return Care.fighting(new Care.Body(health, 0, 20, false, false, false, hurting, false), new Care.Carried(64, apples, 60, 0), Care.Do.NOTHING, 1000, hard);
    }

    /** A server that is behind can leave one standing there that no hit does anything to. */
    @Test void doesNotHitTheSameOneForEver() {
        fight(3000, foe(0.5, 3));
        assertTrue(hits.getLast() < 1300, "still at it after " + hits.getLast() + " ticks");
    }

    @Test void doesNotFightOnGravelOverAHole() {
        w.stand(0.5, 64, 0.5);
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) flat.set(x, 63, z, Kind.GRAVEL);
        assertTrue(Fight.able(w, List.of(foe(0.5, 3))));
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) flat.set(x, 62, z, Kind.AIR);
        assertFalse(Fight.able(w, List.of(foe(0.5, 3))));
    }

    @Test void takesOnMoreCreepersWhereItCannotFlyOff() {
        w.stand(0.5, 64, 0.5);
        var three = List.of(creeper(1, 5, 0.5), creeper(2, 0.5, 5), creeper(3, -5, 0.5));
        assertFalse(Fight.able(w, three));
        assertTrue(Fight.able(w, three, Fight.Dare.CREEPERS));
        assertFalse(Fight.able(w, List.of(three.get(0), foe(0.5, 3)), Fight.Dare.CREEPERS), "not with others");
        var four = new java.util.ArrayList<>(three);
        four.add(creeper(4, 4, 4));
        assertFalse(Fight.able(w, four, Fight.Dare.CREEPERS));
        assertTrue(Fight.able(w, four, Fight.Dare.ALL));
    }

    private static Fight.Foe creeper(int id, double x, double z) { return new Fight.Foe(id, Fight.Type.CREEPER, x, 64, z, 0.6, 1.7); }

    @Test void doesNotFightOnIce() {
        w.stand(0.5, 64, 0.5);
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) flat.set(x, 63, z, Kind.ICE);
        assertFalse(Fight.able(w, List.of(foe(0.5, 3))));
    }

    @Test void doesNotFightWithLavaBehindIt() {
        for (int x = -9; x <= 9; x++) for (int z = -9; z < -1; z++) flat.set(x, 63, z, Kind.LAVA);
        for (int x = -9; x <= 9; x++) for (int z = 2; z < 9; z++) flat.set(x, 63, z, Kind.LAVA);
        w.stand(0.5, 64, 0.5);
        assertFalse(Fight.able(w, List.of(foe(0.5, 3))), "pushed into the lava");
        assertTrue(Fight.able(w, List.of(foe(3, 0.5))), "pushed along the land");
    }
}
