package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.flight.Box;
import dev.chxis.zenithpilot.core.WorldMap.Seen;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SkipTest {
    /** More of them with BOXES=3000 in the environment, which takes minutes. */
    private static final int BOXES = Integer.parseInt(System.getenv().getOrDefault("BOXES", "300"));

    /** A made-up map, and a server that sends land as the real one does, without the corners. */
    static final class Ground implements Seen {
        final Map<Long, int[]> squares = new HashMap<>();
        /** Chunks to each side that the bot sees. */
        int view = 13;
        private int lastX = Integer.MIN_VALUE, lastZ;

        static long at(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }
        @Override public int[] square(int x, int z) { return squares.computeIfAbsent(at(x, z), k -> new int[32]); }
        void set(int x, int z) { square(x >> 5, z >> 5)[z & 31] |= 1 << (x & 31); }
        boolean has(int x, int z) { return (square(x >> 5, z >> 5)[z & 31] >> (x & 31) & 1) != 0; }
        void patch(int x1, int z1, int x2, int z2) { for (int z = z1; z <= z2; z++) for (int x = x1; x <= x2; x++) set(x, z); }
        void trail(double x, double z, double angle, int length, int wide) {
            for (int i = 0; i < length; i++) {
                int cx = (int) Math.floor(x + Math.cos(angle) * i), cz = (int) Math.floor(z + Math.sin(angle) * i);
                patch(cx - wide, cz - wide, cx + wide, cz + wide);
            }
        }
        Ground copy() {
            Ground g = new Ground();
            g.view = view;
            squares.forEach((k, v) -> g.squares.put(k, v.clone()));
            return g;
        }
        /** What is sent at a place. */
        void from(double x, double z) {
            int cx = (int) Math.floor(x / 16), cz = (int) Math.floor(z / 16);
            if (cx == lastX && cz == lastZ) return;
            lastX = cx;
            lastZ = cz;
            for (int dz = -view; dz <= view; dz++) for (int dx = -view; dx <= view; dx++) {
                int a = Math.max(0, Math.abs(dx) - 2), b = Math.max(0, Math.abs(dz) - 2);
                if (a * a + b * b < (view - 1) * (view - 1)) set(cx + dx, cz + dz);
            }
        }
    }

    private static PatternFlight flight(Legs legs, boolean arriving) { return new PatternFlight(legs, legs.start(), arriving, () -> 30); }

    private record Flown(Ground ground, double blocks, double turned, List<Vec2> way) { }

    /** Flies it as the bot does: it looks at the map once a second. Until the box is done, or a spiral or lanes are at that leg. */
    private static Flown fly(Ground ground, PatternFlight f, Sim sim, long until, double most) {
        sim.follow(f);
        double blocks = 0, turned = 0, yaw = sim.yaw;
        List<Vec2> way = new ArrayList<>();
        for (int t = 0; !f.isDone() && legs(f).leg() < until; t++) {
            if (t % 20 == 0) {
                f.look(ground, t % 400 == 0);
                way.add(sim.at());
            }
            double x = sim.x, z = sim.z;
            sim.tick();
            // What the way there happens to show depends on where it begins.
            if (legs(f).skips() || !arriving(f)) ground.from(sim.x, sim.z);
            blocks += Math.hypot(sim.x - x, sim.z - z);
            turned += Math.abs(Math.IEEEremainder(sim.yaw - yaw, 360));
            yaw = sim.yaw;
            if (blocks > most) fail("Still not done after " + Math.round(blocks) + " blocks: " + f.describe() + " " + sim.at());
        }
        return new Flown(ground, blocks, turned, way);
    }

    private static Flown fly(Ground ground, PatternFlight f, Sim sim, double most) { return fly(ground, f, sim, Long.MAX_VALUE, most); }

    private static boolean arriving(PatternFlight f) { return f.goal() != null; }

    private static Legs legs(PatternFlight f) {
        SavedTask s = new SavedTask();
        f.store(s);
        return s.legs;
    }

    /** Chunks that the usual flight has shown and the other one hasn't. */
    private static void whole(Ground usual, Ground less, int x1, int z1, int x2, int z2, String what) {
        int missed = 0;
        StringBuilder where = new StringBuilder();
        for (int z = z1; z <= z2; z++) for (int x = x1; x <= x2; x++) if (usual.has(x, z) && !less.has(x, z) && missed++ < 10) where.append(x).append(",").append(z).append(" ");
        assertEquals(0, missed, what + ": " + where);
    }

    private static Ground random(Random r, int width, int depth) {
        Ground g = new Ground();
        int kind = r.nextInt(6);
        if (kind != 1) for (int i = r.nextInt(3); i >= 0; i--) {
            int w = width / 6 + r.nextInt(width / 2), h = depth / 6 + r.nextInt(depth), x = r.nextInt(width) - w / 2, z = r.nextInt(depth) - h / 2;
            g.patch(x, z, x + w, z + h);
        }
        if (kind != 0) for (int i = r.nextInt(7); i >= 0; i--) g.trail(r.nextInt(width), r.nextInt(depth), r.nextDouble() * Math.PI * 2, width, 3 + r.nextInt(10));
        // Single chunks that are missing in the middle of known land.
        if (kind == 5) for (int i = 0; i < 20; i++) {
            int x = r.nextInt(width), z = r.nextInt(depth);
            g.square(x >> 5, z >> 5)[z & 31] &= ~(1 << (x & 31));
        }
        return g;
    }

    /** The most important one: what today's lanes would have shown is known at the end, for any map, gap and corner. */
    @Test void noHolesInAnyBox() {
        Random r = new Random(5);
        int cut = 0;
        for (int i = 0; i < BOXES; i++) {
            // Some are big enough to be cut in parts.
            boolean big = i % 10 == 0;
            int width = 40 + r.nextInt(big ? 560 : 160), depth = 20 + r.nextInt(big ? 560 : 160), view = (big ? 9 : 4) + r.nextInt(big ? 5 : 10), gap = Math.max(1, 2 * view + 1 - r.nextInt(4));
            Ground map = random(r, width, depth);
            if (big && r.nextBoolean()) {
                int x = r.nextInt(width / 2), w = width / 4 + r.nextInt(width / 4);
                map.patch(x, 0, x + w, depth);
            }
            Ground plain = map.copy();
            map.view = plain.view = view;
            Box box = Box.of(0, 0, width - 1, depth - 1);
            Vec2 from = new Vec2(r.nextInt(-3000, 6000), r.nextInt(-3000, 6000));
            double yaw = r.nextInt(360);
            Flown old = fly(plain, flight(Legs.box(box, from, gap), true), new Sim(from.x(), from.z(), yaw), 1e7);
            Legs legs = new Skip(map).start(box, from, gap);
            if (legs != null) fly(map, flight(legs, true), new Sim(from.x(), from.z(), yaw), old.blocks * 1.3 + 6000);
            whole(plain, map, 0, 0, width - 1, depth - 1, "Map " + i + ", " + width + " by " + depth + ", gap " + gap + ", view " + view);
            if (legs != null && legs.all() != legs.area() && !legs.all().equals(legs.area())) cut++;
        }
        System.out.println(cut + " of " + BOXES + " boxes were cut, no holes");
        assertTrue(cut > 0);
    }

    /** Kicks with a restart from the disk, a map that isn't read yet, and someone who changes the gap or turns it off and on. */
    @Test void noHolesWhateverHappens() {
        Random r = new Random(8);
        for (int i = 0; i < BOXES / 3; i++) {
            int width = 60 + r.nextInt(300), depth = 60 + r.nextInt(300), view = 7 + r.nextInt(7), gap = 2 * view - 1 - r.nextInt(3);
            Ground map = random(r, width, depth);
            map.view = view;
            Box box = Box.of(0, 0, width - 1, depth - 1);
            Vec2 from = new Vec2(r.nextInt(-3000, 6000), r.nextInt(-3000, 6000));
            boolean[] late = {true};
            Seen seen = (x, z) -> late[0] && r.nextInt(3) == 0 ? null : map.square(x, z);
            Legs legs = new Skip(seen).start(box, from, gap);
            if (legs == null) continue;
            PatternFlight f = flight(legs, true);
            f.reading();
            Sim sim = new Sim(from.x(), from.z(), 0);
            sim.follow(f);
            int next = 200;
            for (int t = 0; !f.isDone(); t++) {
                assertTrue(t < 400_000, "never done: " + i);
                late[0] = t < 400;
                if (t % 20 == 0) f.look(seen, t % 400 == 0);
                sim.tick();
                map.from(sim.x, sim.z);
                if (--next > 0) continue;
                next = 500 + r.nextInt(6000);
                switch (r.nextInt(5)) {
                    case 0 -> f.setGap(2 * view - 1 - r.nextInt(view));
                    case 1 -> f.skip(!f.skips());
                    case 2 -> {
                        sim.x += r.nextInt(-2000, 2000);
                        sim.z += r.nextInt(-2000, 2000);
                    }
                    default -> {
                        SavedTask s = new SavedTask();
                        f.store(s);
                        s = SavedTask.GSON.fromJson(SavedTask.GSON.toJson(s), SavedTask.class);
                        assertTrue(s.legs.valid());
                        f = new PatternFlight(s.legs, s.spot, s.arriving, () -> 30);
                        sim = new Sim(sim.x + r.nextInt(-200, 200), sim.z, r.nextInt(360));
                        sim.follow(f);
                    }
                }
            }
            int missed = 0;
            StringBuilder where = new StringBuilder();
            // Which corners beside the edge a lane shows depends on where it turns, without this as well.
            for (int z = 0; z < depth; z++) for (int x = 0; x < width; x++) if (!map.has(x, z) && Math.min(Math.min(x, width - 1 - x), Math.min(z, depth - 1 - z)) > 4 && missed++ < 10) where.append(x).append(",").append(z).append(" ");
            assertEquals(0, missed, "Map " + i + ", " + width + " by " + depth + ", gap " + gap + ", view " + view + ": " + where);
        }
    }

    @Test void noHolesInSpiralsAndLanes() {
        Random r = new Random(6);
        double before = 0, after = 0;
        for (int i = 0; i < 200; i++) {
            int view = 5 + r.nextInt(9), gap = 2 * view + 1 - r.nextInt(4), side = 14 * gap;
            boolean spiral = i % 2 == 0;
            Ground map = random(r, side, side), plain = map.copy();
            map.view = plain.view = view;
            // At any place, as it would be when someone starts it.
            Vec2 start = spiral ? new Vec2(side * 8 + r.nextInt(-400, 400), side * 8 + r.nextInt(-400, 400)) : new Vec2(r.nextInt(300), r.nextInt(300));
            long legs = 18;
            int yaw = spiral ? r.nextInt(4) * 90 : r.nextBoolean() ? 0 : -r.nextInt(90);
            Legs a = spiral ? Legs.spiral(start, yaw, gap) : Legs.lanes(start, yaw, gap, side * 12), b = a.copy();
            b.skip(true, 0);
            Flown old = fly(plain, flight(a, false), new Sim(start.x(), start.z(), yaw), legs + 1, 1e7);
            PatternFlight f = flight(b, false);
            Flown now = fly(map, f, new Sim(start.x(), start.z(), yaw), legs, old.blocks * 1.2 + 3000);
            // The side that it was on may not be done. A lane or two more show what the last one leaves for the next.
            fly(map, f, at(now, map, f), legs + 5, 1e7);
            before += old.blocks;
            after += now.blocks;
            int mid = (int) Math.floor(start.x() / 16), middle = (int) Math.floor(start.z() / 16), out = 3 * gap;
            if (spiral) whole(plain, map, mid - out, middle - out, mid + out, middle + out, "Spiral " + i);
            else {
                int missed = 0;
                // Only what lies beside the lanes.
                for (int z = -side; z < 2 * side; z++) for (int x = -2 * side; x < 2 * side; x++) if (plain.has(x, z) && !map.has(x, z)) {
                    Vec2 c = new Vec2(x * 16 + 8, z * 16 + 8);
                    if (beside(a, c, start, yaw, side * 12, gap, 8)) missed++;
                }
                assertEquals(0, missed, "Lanes " + i + " yaw " + yaw);
            }
        }
        System.out.printf(Locale.ROOT, "Spirals and lanes: %.0f%% less%n", 100 * (1 - after / before));
    }

    private static Sim at(Flown f, Ground g, PatternFlight p) {
        SavedTask s = new SavedTask();
        p.store(s);
        Sim sim = new Sim(s.spot.x(), s.spot.z(), 0);
        return sim;
    }

    private static boolean beside(Legs l, Vec2 c, Vec2 start, double yaw, double length, int gap, int lanes) {
        double t = Math.toRadians(yaw), dx = c.x() - start.x(), dz = c.z() - start.z(), a = -Math.sin(t) * dx + Math.cos(t) * dz, s = -Math.cos(t) * dx - Math.sin(t) * dz;
        return a > 0 && a < length && s > -gap * 8 && s < (lanes - 0.5) * gap * 16;
    }

    @Test void nothingKnownIsFlownAsAlways() {
        for (Shape one : Shape.values()) {
            Legs was = one.make.get(), is = one.make.get();
            if (one == Shape.BOX) is = new Skip(new Ground()).start(is.area(), new Vec2(0, 0), 25);
            is.skip(true, 0);
            PatternFlight a = flight(was, false), b = flight(is, false);
            b.look(new Ground(), true);
            List<Vec2> before = a.ahead(30), now = b.ahead(30);
            // Only at the corners of a box it goes a little further out.
            for (int i = 0; i < before.size(); i++) assertEquals(0, before.get(i).distance(now.get(i)), 0.01, one + " " + i);
            assertEquals(a.secondsLeft(), b.secondsLeft(), 0.01);
        }
    }

    /** What it saves, on maps like those a search begins with: land 800 by 500 chunks, lanes 25 apart, and 13 chunks seen to each side. */
    @Test void saves() {
        int width = 800, depth = 500;
        for (String kind : List.of("nothing known", "a patch at the edge", "a patch in a corner", "a patch in the middle", "a strip right across", "six trails", "patches and trails")) {
            Random r = new Random(3);
            double before = 0, after = 0, turnedBefore = 0, turnedAfter = 0, land = 0;
            for (int i = 0; i < 6; i++) {
                Ground map = new Ground();
                int w = width / 4 + r.nextInt(width / 4), h = depth / 4 + r.nextInt(depth / 4), x = 60 + r.nextInt(width - w - 120), z = 60 + r.nextInt(depth - h - 120);
                switch (kind) {
                    case "a patch at the edge" -> { if (i % 2 == 0) map.patch(0, 0, w, depth); else map.patch(0, depth - h, width, depth); }
                    case "a patch in a corner" -> map.patch(0, 0, w + 100, h + 60);
                    case "a patch in the middle" -> map.patch(x, z, x + w, z + h);
                    case "a strip right across" -> map.patch(x, 0, x + w, depth);
                    case "patches and trails" -> {
                        for (int k = 0; k < 3; k++) {
                            int px = r.nextInt(width) - w / 2, pz = r.nextInt(depth) - h / 2;
                            map.patch(px, pz, px + w, pz + h);
                        }
                    }
                    default -> { }
                }
                if (kind.contains("trails")) for (int k = 0; k < 6; k++) map.trail(r.nextInt(width), r.nextInt(depth), r.nextDouble() * Math.PI * 2, 900, 8 + r.nextInt(6));
                for (int cz = 0; cz < depth; cz++) for (int cx = 0; cx < width; cx++) if (map.has(cx, cz)) land++;
                Ground plain = map.copy();
                Box box = Box.of(0, 0, width - 1, depth - 1);
                Vec2 from = new Vec2(-200, -200);
                Flown old = fly(plain, flight(Legs.box(box, from, 25), true), new Sim(from.x(), from.z(), 0), 1e7);
                Legs legs = new Skip(map).start(box, from, 25);
                Flown now = fly(map, flight(legs, true), new Sim(from.x(), from.z(), 0), 1e7);
                whole(plain, map, 0, 0, width - 1, depth - 1, kind);
                before += old.blocks;
                after += now.blocks;
                turnedBefore += old.turned;
                turnedAfter += now.turned;
            }
            System.out.printf(Locale.ROOT, "%-24s %3.0f%% known, %5.1f%% less, turns %.0f and %.0f degrees%n", kind, 100 * land / 6 / width / depth, 100 * (1 - after / before), turnedBefore / 6, turnedAfter / 6);
            assertTrue(after < before * 1.02, kind);
            assertTrue(turnedAfter < turnedBefore * 1.3 + 400, kind + " turns more");
        }
    }

    @Test void timing() {
        for (int side : new int[]{1000, 2000, 4000}) {
            Ground map = new Ground();
            Random r = new Random(4);
            for (int i = 0; i < 4; i++) { int x = r.nextInt(side), z = r.nextInt(side); map.patch(x, z, x + side / 4, z + side / 3); }
            for (int i = 0; i < 10; i++) map.trail(r.nextInt(side), r.nextInt(side), r.nextDouble() * 6, side, 12);
            for (int k = 0; k < 2; k++) {
                long t = System.nanoTime();
                Legs l = new Skip(map).start(Box.of(0, 0, side - 1, side * 3 / 4), new Vec2(0, 0), 25);
                long m = System.nanoTime();
                new Skip(map).route(l, 0);
                System.out.println("OUT " + side + " start " + (m - t) / 1_000_000 + " ms, route " + (System.nanoTime() - m) / 1_000_000 + " ms, parts " + !l.all().equals(l.area()));
            }
        }
    }

    private enum Shape {
        BOX(() -> Legs.box(Box.of(0, 0, 300, 200), new Vec2(0, 0), 25)), LANES(() -> Legs.lanes(new Vec2(0, 0), 30, 25, 5000)), SPIRAL(() -> Legs.spiral(new Vec2(0, 0), 0, 25));
        final java.util.function.Supplier<Legs> make;
        Shape(java.util.function.Supplier<Legs> make) { this.make = make; }
    }
}
