package dev.chxis.zenithpilot.ground;

import dev.chxis.zenithpilot.core.EnderChests;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/** Obsidian out of ender chests, on a server with lag that refuses and forgets things. */
class ChestMineTest {
    private static final int RUNS = 400 * Integer.getInteger("many", 1), GOAL = EnderChests.GOAL;

    private final ChestMine.Kept kept = new ChestMine.Kept();

    private World world(Blocks land, long seed) {
        World w = new World(land, new Random(seed));
        w.bag.put(Stuff.OBSIDIAN, 24);
        w.bag.put(Stuff.CHEST, 60);
        w.bag.put(Stuff.PLAIN_PICKAXE, 1);
        w.stand(0.5, 64, 0.5);
        return w;
    }

    private ChestMine mine(World w) { return new ChestMine(kept, GOAL, 6, () -> { }); }

    private ChestMine run(World w) { return run(w, i -> { }, () -> null); }
    /** @param other gives another one when the one before is gone, such as after a fight or a login */
    private ChestMine run(World w, Consumer<Integer> each, Supplier<ChestMine> other) {
        ChestMine m = mine(w);
        for (int i = 0; i < 20_000 && m.state() == ChestMine.State.WORKING; i++) {
            each.accept(i);
            ChestMine next = other.get();
            if (next != null) m = next;
            w.run(m.tick(w, w.alive()));
        }
        assertNotEquals(ChestMine.State.WORKING, m.state(), "it has to end");
        return m;
    }

    private static void failed(ChestMine m, String why) {
        assertEquals(ChestMine.State.FAILED, m.state());
        assertTrue(m.why().contains(why), m.why());
    }

    @Test void onlyAsManyAsItNeeds() {
        World w = world(new Flat(), 1);
        ChestMine m = run(w);
        assertEquals(ChestMine.State.DONE, m.state(), m.why());
        assertEquals(40, w.bag.get(Stuff.OBSIDIAN));
        assertEquals(58, w.bag.get(Stuff.CHEST));
        assertEquals(0, w.count(Kind.PART), "nothing stays behind");
        assertTrue(w.tick < 600, w.tick + " ticks");
    }

    @Test void enoughAlreadyTouchesNothing() {
        World w = world(new Flat(), 1);
        w.bag.put(Stuff.OBSIDIAN, GOAL);
        assertEquals(ChestMine.State.DONE, run(w).state());
        assertEquals(0, w.clicks);
    }

    /** 100 to 200 ms each way, clicks the server takes back, silence, plants and bumps, and obsidian that rolls. */
    @Test void withLagAndRefusals() {
        int chests = 0, gaveUp = 0;
        for (int seed = 0; seed < RUNS; seed++) {
            kept.chest = null;
            reset();
            Random r = new Random(seed);
            Flat f = new Flat();
            for (int i = 0; i < r.nextInt(14); i++) f.set(r.nextInt(-7, 8), 64, r.nextInt(-7, 8), r.nextInt(4) == 0 ? Kind.GROUND : Kind.PLANT);
            f.set(0, 64, 0, Kind.AIR);
            World w = world(f, seed);
            w.bag.put(Stuff.OBSIDIAN, r.nextInt(30));
            w.delay = seed % 5;
            w.refuse = seed % 3 == 0 ? 0.1 : 0;
            w.silent = seed % 4 == 0 ? 0.002 : 0;
            w.roll = r.nextDouble(1.2);
            ChestMine m = run(w);
            if (m.state() == ChestMine.State.FAILED) gaveUp++;
            else {
                assertTrue(w.bag.get(Stuff.OBSIDIAN) >= GOAL && w.bag.get(Stuff.OBSIDIAN) < GOAL + 8, seed + ": " + w.bag);
                assertEquals(0, w.count(Kind.PART), "seed " + seed + " leaves one behind");
            }
            chests += 60 - w.bag.get(Stuff.CHEST);
        }
        assertTrue(gaveUp <= RUNS / 50, gaveUp + " of " + RUNS + " gave up");
        assertTrue(chests > RUNS);
    }

    private void reset() {
        kept.chest = null;
        kept.put = kept.lost = kept.refused = kept.opened = 0;
        kept.ticks = 0;
    }

    /** At any moment: before the click, with the chest there, or with the obsidian lying there. */
    @Test void goesOnAfterAKick() {
        int lay = 0, stood = 0, gaveUp = 0;
        for (int seed = 0; seed < RUNS; seed++) {
            reset();
            World w = world(new Flat(), seed);
            w.delay = seed % 5;
            int at = new Random(seed).nextInt(10, 420);
            boolean back = seed % 4 == 3;
            int[] tick = {0};
            int[] seen = new int[2];
            ChestMine m = run(w, i -> {
                tick[0] = i;
                if (back && i == at / 2) w.save();
                if (i != at) return;
                seen[0] = w.lying.size();
                seen[1] = w.count(Kind.PART);
                w.cut(back);
            }, () -> tick[0] == at ? mine(w) : null);
            if (!back) assertEquals(ChestMine.State.DONE, m.state(), seed + ": " + m.why());
            if (m.state() == ChestMine.State.FAILED) gaveUp++;
            else assertTrue(w.bag.get(Stuff.OBSIDIAN) >= GOAL, seed + ": " + w.bag);
            if (!back) assertEquals(0, w.count(Kind.PART), "seed " + seed + " leaves one behind");
            lay += seen[0];
            stood += seen[1];
        }
        assertTrue(lay > 5 && stood > 20, lay + " lay there, " + stood + " stood there");
        assertEquals(0, gaveUp);
    }

    /** A fight, a meal or a hit in between, and it stands somewhere else after that. */
    @Test void goesOnAfterAMonster() {
        for (int seed = 0; seed < RUNS; seed++) {
            reset();
            World w = world(new Flat(), seed);
            w.delay = seed % 5;
            Random r = new Random(seed);
            int at = r.nextInt(10, 300);
            int[] tick = {0};
            ChestMine m = run(w, i -> {
                tick[0] = i;
                if (i == at) for (int k = 0; k < 5; k++) w.run(new Act(r.nextInt(360), 0, true, false, false, null));
            }, () -> tick[0] == at ? mine(w) : null);
            assertEquals(ChestMine.State.DONE, m.state(), seed + ": " + m.why());
            assertEquals(0, w.count(Kind.PART), "seed " + seed + " leaves one behind");
        }
    }

    /** One that stands there already may be anyone's. */
    @Test void neverMinesAnother() {
        Flat f = new Flat();
        World w = world(f, 3);
        for (Side s : Side.FLAT) {
            Cell c = new Cell(0, 64, 0).to(s);
            f.set(c.x(), c.y(), c.z(), Kind.PART);
            w.chests.add(c);
            w.foreign.add(c);
        }
        failed(run(w), "no dry and level place");
        assertEquals(0, w.mined);
        // And beside one it still finds room for its own.
        reset();
        World near = world(new Flat() {{ set(3, 64, 0, Kind.PART); }}, 4);
        near.chests.add(new Cell(3, 64, 0));
        near.foreign.add(new Cell(3, 64, 0));
        assertEquals(ChestMine.State.DONE, run(near).state());
    }

    @Test void withoutAPickaxeForIt() {
        World w = world(new Flat(), 1);
        w.bag.put(Stuff.PLAIN_PICKAXE, 0);
        failed(run(w), "without Silk Touch");
        assertEquals(0, w.clicks, "and it puts none there that it can't take away again");
    }

    @Test void thePickaxeWearsOutOnTheWay() {
        World w = world(new Flat(), 1);
        ChestMine m = run(w, i -> { if (w.mined == 1) w.bag.put(Stuff.PLAIN_PICKAXE, 0); }, () -> null);
        failed(m, "pickaxe");
        assertEquals(32, w.bag.get(Stuff.OBSIDIAN));
    }

    @Test void withoutRoomInTheBag() {
        World w = world(new Flat(), 1);
        w.room = 7;
        failed(run(w), "no room");
        assertEquals(0, w.clicks);
    }

    @Test void keepsTwoForTheOwner() {
        World w = world(new Flat(), 1);
        w.bag.put(Stuff.CHEST, 3);
        failed(run(w), "keeps 2");
        assertEquals(2, w.bag.get(Stuff.CHEST));
        assertEquals(32, w.bag.get(Stuff.OBSIDIAN), "the one it may use is in the bag");
    }

    @Test void theServerTakesNone() {
        World w = world(new Flat(), 1);
        w.noChests = true;
        failed(run(w), "takes no ender chest");
        assertEquals(60, w.bag.get(Stuff.CHEST));
        assertTrue(w.clicks <= 9, w.clicks + " clicks");
    }

    @Test void aChestOpensInstead() {
        World w = world(new Flat(), 1);
        w.opens = true;
        failed(run(w), "opened");
        assertFalse(w.window, "and it is closed again");
        assertEquals(60, w.bag.get(Stuff.CHEST));
    }

    /** Something else has picked it up, or it fell where nobody gets to. It only counts what is in the bag. */
    @Test void theObsidianIsGone() {
        World w = world(new Flat(), 1);
        failed(run(w, i -> w.lying.clear(), () -> null), "no obsidian came into the bag");
        assertEquals(24, w.bag.get(Stuff.OBSIDIAN));
        assertEquals(3, w.mined);
    }

    @Test void walksToWhatRolledAway() {
        for (int seed = 0; seed < 100; seed++) {
            reset();
            World w = world(new Flat(), seed);
            w.roll = 3.5;
            ChestMine m = run(w);
            assertEquals(ChestMine.State.DONE, m.state(), seed + ": " + m.why());
            assertEquals(40, w.bag.get(Stuff.OBSIDIAN));
        }
    }

    /** Nothing above the ground but one row, or a few blocks. */
    @Test void tooNarrow() {
        for (int wide = 0; wide <= 1; wide++) {
            reset();
            int half = wide;
            World w = world(new Flat() {
                @Override public Kind at(int x, int y, int z) { return y == 63 ? Math.abs(z) <= half ? Kind.GROUND : Kind.AIR : y < 50 ? Kind.GROUND : Kind.AIR; }
            }, 1);
            failed(run(w), "no dry and level place");
            assertEquals(0, w.clicks);
        }
    }

    @Test void notBesideLavaWaterOrAnEdge() {
        for (Kind k : new Kind[]{Kind.LAVA, Kind.WATER, Kind.FIRE, Kind.ICE, Kind.HARM}) for (int d = 0; d <= 3; d++) {
            Flat f = new Flat();
            f.set(d, 63, 0, k);
            assertFalse(ChestMine.good(f, new Cell(0, 64, 0)), k + " " + d + " blocks away");
        }
        Flat f = new Flat();
        assertTrue(ChestMine.good(f, new Cell(0, 64, 0)));
        for (int y = 63; y > 60; y--) f.set(2, y, 1, Kind.AIR);
        assertFalse(ChestMine.good(f, new Cell(0, 64, 0)), "a hole that the obsidian falls into");
        Flat below = new Flat();
        below.set(1, 62, 0, Kind.LAVA);
        assertFalse(ChestMine.good(below, new Cell(0, 64, 0)), "right below the ground");
    }

    /** Hills, lakes, trees and lava. It finds a place or says that there is none, and never stands in anything bad. */
    @Test void onRealLand() {
        int done = 0;
        for (int seed = 0; seed < RUNS; seed++) {
            reset();
            Hills land = new Hills(seed);
            Cell feet = Site.surface(land, 0, 0);
            if (!Walk.standable(land, feet)) continue;
            World w = world(land, seed);
            w.stand(0.5, feet.y(), 0.5);
            w.delay = seed % 5;
            w.roll = (seed % 7) / 4.0;
            ChestMine m = run(w, i -> assertFalse(Walk.inTrouble(w)), () -> null);
            assertTrue(w.worstFall < 3);
            assertEquals(0, w.count(Kind.PART), "seed " + seed + " leaves one behind: " + m.why());
            if (m.state() == ChestMine.State.DONE) done++;
        }
        assertTrue(done > RUNS / 5, done + " of " + RUNS);
    }

    /** On the local server it came down on a slope once, and had to give up there. */
    @Test void whereItLandsIsEnough() {
        int landed = 0, without = 0;
        for (int seed = 0; seed < RUNS * 4; seed++) {
            Hills land = new Hills(seed, seed % 3);
            Cell feet = Site.surface(land, 0, 0);
            if (feet == null || Site.wrong(land, feet, java.util.List.of()) != null) continue;
            if (!ChestMine.room(land, feet)) {
                without++;
                continue;
            }
            reset();
            World w = world(land, seed);
            w.stand(0.5, feet.y(), 0.5);
            w.delay = seed % 5;
            ChestMine m = run(w);
            assertEquals(ChestMine.State.DONE, m.state(), seed + ": " + m.why());
            landed++;
        }
        assertTrue(landed > RUNS / 20, landed + " places, and " + without + " without room");
    }

    @Test void endsInTime() {
        World w = world(new Flat(), 1);
        kept.ticks = 5990;
        failed(run(w), "too long");
    }
}
