package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.chunk.Chunk;
import dev.chxis.zenithpilot.ground.SkyServer;
import dev.chxis.zenithpilot.trip.Trip;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static com.zenith.Globals.*;

/** Cuts the connection at any moment of the portal in the air. */
class RejoinTest {
    private final Path folder = folder();

    /** Not a TempDir: something may still write there at the end, and then Windows can't delete it. */
    private static Path folder() {
        try {
            return Files.createTempDirectory(Files.createDirectories(Path.of("build/tmp")), "rejoin");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
    private SkyClient s;
    private final StringBuilder steps = new StringBuilder();
    private String was = "";

    private void step() {
        s.step();
        String now = s.c.doing().replaceAll("\\d+", "#");
        if (!now.equals(was)) steps.append(String.format("%n      %5d Y %.1f X %.1f Z %.1f g%s f%s %s", s.ticks, s.server.y(), s.server.x(), s.server.z(), s.server.gliding() ? 1 : 0, s.server.onGround() ? 1 : 0, was = now));
    }

    private void cut(Random r) {
        int away = r.nextInt(3) == 0 ? 0 : r.nextInt(60), health = r.nextInt(20);
        steps.append(String.format("%n      %5d CUT Y %.1f, no land for %d, no health for %d", s.ticks, s.server.y(), away, health));
        s.c.joinAgain();
        s.c.know(false);
        var cache = CACHE.getChunkCache().getCache();
        Map<Long, Chunk> all = new HashMap<>();
        for (var e : cache.long2ObjectEntrySet()) all.put(e.getLongKey(), e.getValue());
        if (away > 0) cache.clear();
        for (int i = 0; i < Math.max(away, health); i++) {
            if (i == away) all.forEach((k, v) -> cache.put(k.longValue(), v));
            if (i == health) s.c.know(true);
            step();
        }
        all.forEach((k, v) -> cache.put(k.longValue(), v));
        s.c.know(true);
    }

    private void runs(boolean nether, int cuts, int n) throws Exception {
        int lost = 0, spent = 0, good = 0, bad = 0, low = 0;
        var took = new ArrayList<Integer>();
        var why = new TreeMap<String, Integer>();
        for (int seed = 0; seed < n; seed++) {
            if (s != null) {
                ((NetherWings) FakeClient.get(s.c.fly, "wings")).begin();
                s.c.end();
            }
            steps.setLength(0);
            was = "";
            Random r = new Random(seed * 31L + cuts);
            Path f = Files.createDirectories(folder.resolve(nether + "-" + cuts + "-" + seed));
            s = new SkyClient(f);
            int ms = new int[]{0, 50, 120}[seed % 3];
            s.world(false, 300, seed, ms);
            s.c.fly.beginTrip(40_000, 0);
            s.c.settle();
            if (nether) {
                s.c.config.highwayBlocks = s.c.config.spawnBlocks = 0;
                s.c.saved().leg = Trip.Leg.FLY;
                s.c.saved().x = 160;
                s.world(true, 100, seed, ms);
            }
            int[] at = new int[cuts];
            // Counted from the first click at the air.
            for (int i = 0; i < cuts; i++) at[i] = r.nextInt(i == 0 ? 120 : 200);
            int since = -1, next = 0;
            String how = null;
            for (int t = 0; t < 5000 && how == null; t++) {
                step();
                if (since < 0 && s.server.airClicks() > 0) since = 0;
                else if (since >= 0) since++;
                if (since >= 0 && next < cuts && since >= at[next]) {
                    cut(r);
                    next++;
                    since = 0;
                }
                if (!s.c.outs.isEmpty()) how = "out " + s.c.outs + " " + s.c.warning().replaceAll("[0-9]+", "#");
                else if (s.inPortal()) how = "portal";
                else if (s.server.y() < SkyClient.FLOOR + 3) how = "on the floor";
            }
            if (how == null) how = "too late " + s.c.doing();
            if (nether && s.server.obsidian() < SkyServer.OBSIDIAN - 10) {
                lost++;
                spent += SkyServer.OBSIDIAN - 10 - s.server.obsidian();
                if (lost < 4) System.out.println("LOST " + (SkyServer.OBSIDIAN - 10 - s.server.obsidian()) + " obsidian, seed " + seed + steps);
            }
            why.merge(how, 1, Integer::sum);
            took.add(s.ticks);
            if (how.equals("portal") && s.server.wrong().isEmpty()) good++;
            else {
                if (bad++ < 3) System.out.println("BAD " + (nether ? "nether" : "overworld") + " cuts " + cuts + " seed " + seed + ": " + how + " " + s.server.wrong() + steps);
            }
            if (s.lowest < (nether ? 70 : 250)) low++;
        }
        Collections.sort(took);
        System.out.println("RESULT " + (nether ? "nether" : "overworld") + " cuts " + cuts + ": " + good + " good, " + bad + " bad, " + low + " low, " + lost + " built twice for " + spent + " obsidian more, ticks " + took.get(took.size() / 2) + " to " + took.getLast() + " " + why);
        assertEquals(java.util.Set.of("portal"), why.keySet());
        // The one block that was on its way when the connection went is gone, but it never builds a second portal.
        assertTrue(spent <= lost * cuts, spent + " obsidian more in " + lost + " trips");
    }

    @Test void overworldOnce() throws Exception { runs(false, 1, 20); }
    @Test void netherOnce() throws Exception { runs(true, 1, 25); }
    @Test void overworldThrice() throws Exception { runs(false, 3, 15); }
    @Test void netherThrice() throws Exception { runs(true, 3, 15); }

    /** Pushes, hits, totems, ghasts and cut connections, all in the middle of it. */
    private void chaos(boolean nether, int n, int from) throws Exception {
        int good = 0, bad = 0, low = 0;
        var why = new TreeMap<String, Integer>();
        var took = new ArrayList<Integer>();
        for (int seed = from; seed < from + n; seed++) {
            if (s != null) {
                ((NetherWings) FakeClient.get(s.c.fly, "wings")).begin();
                s.c.end();
            }
            steps.setLength(0);
            was = "";
            Random r = new Random(seed * 77L + 5);
            s = new SkyClient(Files.createDirectories(folder.resolve("c" + nether + seed)));
            int ms = new int[]{0, 50, 120}[seed % 3];
            s.world(false, 300, seed, ms);
            s.c.fly.beginTrip(40_000, 0);
            s.c.settle();
            if (nether) {
                s.c.config.highwayBlocks = s.c.config.spawnBlocks = 0;
                s.c.saved().leg = Trip.Leg.FLY;
                s.c.saved().x = 160;
                s.world(true, 100, seed, ms);
            }
            int since = -1, left = 3 + r.nextInt(3), next = r.nextInt(120), heals = 0, gone = 0, pops = 0;
            String how = null;
            for (int t = 0; t < 6000 && how == null; t++) {
                step();
                if (heals > 0 && --heals == 0) s.c.health = 20;
                if (gone > 0 && --gone == 0) CACHE.getEntityCache().getEntities().remove(77);
                if (since < 0 && s.server.airClicks() > 0) since = 0;
                if (since >= 0 && left > 0 && ++since > next) {
                    left--;
                    since = 0;
                    next = r.nextInt(150);
                    double x = s.server.x(), y = s.server.y(), z = s.server.z(), a = r.nextDouble() * 6.3;
                    int what = r.nextInt(nether ? 4 : 3);
                    steps.append(String.format("%n      %5d EVENT %d at Y %.1f f%s", s.ticks, what, y, s.server.onGround()));
                    if (what == 0) cut(r);
                    else if (what == 1) {
                        if (s.server.onGround()) s.server.push(Math.cos(a) * 1.7, 0.4, Math.sin(a) * 1.7);
                        s.c.health = 14;
                        heals = 100;
                    } else if (what == 2) {
                        s.c.health = 9 + r.nextInt(8);
                        heals = 60 + r.nextInt(100);
                    } else if (what == 3) {
                        s.c.monster(EntityType.GHAST, x + Math.cos(a) * 40, y + 5, z + Math.sin(a) * 40);
                        gone = 100 + r.nextInt(500);
                    } else if (pops++ == 0) {
                        s.c.totem();
                        s.c.health = 1;
                        heals = 60;
                    }
                }
                if (!s.c.outs.isEmpty()) how = "out " + s.c.outs + " " + s.c.warning().replaceAll("[0-9]+", "#");
                else if (s.inPortal()) how = "portal";
                else if (s.server.y() < SkyClient.FLOOR + 3) how = "on the floor";
            }
            if (how == null) how = "too late " + s.c.doing().replaceAll("[0-9]+", "#");
            why.merge(how, 1, Integer::sum);
            took.add(s.ticks);
            if (how.equals("portal") && s.server.wrong().isEmpty()) good++;
            else if (bad++ < 6) System.out.println("BAD " + (nether ? "nether" : "overworld") + " chaos seed " + seed + ": " + how + " " + s.server.wrong() + steps);
            if (s.lowest < (nether ? 65 : 250)) low++;
        }
        Collections.sort(took);
        System.out.println("RESULT " + (nether ? "nether" : "overworld") + " chaos: " + good + " good, " + bad + " bad, " + low + " low, ticks " + took.get(took.size() / 2) + " to " + took.getLast() + " " + why);
        // One that was pushed off flies on, and the land of this test ends 150 blocks out.
        assertTrue(why.keySet().stream().allMatch(k -> k.equals("portal") || !nether && k.startsWith("too late") && k.contains("Waiting for the world")), why.toString());
    }

    /** It lands a bit closer to the bad place than the one it chose, and once came down on the same block forever. */
    @Test void doesNotComeDownOnTheSameBlockForever() throws Exception { for (int i = 0; i < 8; i++) chaos(true, 1, 1033); }
    @Test void chaosNether() throws Exception { chaos(true, 40, 1000); }
    @Test void chaosOverworld() throws Exception { chaos(false, 25, 1000); }
}
