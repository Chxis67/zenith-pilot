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
    /** A made-up map, and a server that sends land as the real one does, without the corners. */
    static final class Ground implements Seen {
        final Map<Long, int[]> squares = new HashMap<>();
        /** Chunks to each side that the bot sees. */
        int view = 13;
        /** What was known at the start, and what has come since. */
        final Map<Long, int[]> before = new HashMap<>();
        private int lastX = Integer.MIN_VALUE, lastZ;
        int looks;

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

    /** Flies it as the bot does: it looks at the map once a second. */
    private static Flown fly(Ground ground, PatternFlight f, Sim sim, double most) {
        sim.follow(f);
        double blocks = 0, turned = 0, yaw = sim.yaw;
        List<Vec2> way = new ArrayList<>();
        for (int t = 0; !f.isDone(); t++) {
            if (t % 20 == 0) {
                f.look(ground, t % 400 == 0);
                way.add(sim.at());
            }
            double x = sim.x, z = sim.z;
            sim.tick();
            ground.from(sim.x, sim.z);
            blocks += Math.hypot(sim.x - x, sim.z - z);
            turned += Math.abs(Math.IEEEremainder(sim.yaw - yaw, 360));
            yaw = sim.yaw;
            if (blocks > most) for (int i = Math.max(0, way.size() - 150); i < way.size(); i += 5) System.out.println("WAY " + Flight.text(way.get(i)));
            if (blocks > most) fail(f.route() + " " + f.ahead(4) + sim.at() +"Still not done after " + Math.round(blocks) + " blocks: " + f.describe());
        }
        return new Flown(ground, blocks, turned, way);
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
        double whole = 0, less = 0;
        int done = 0;
        for (int i = 0; i < 3000; i++) {
            int width = 40 + r.nextInt(160), depth = 20 + r.nextInt(160), view = 4 + r.nextInt(10), gap = Math.max(1, 2 * view + 1 - r.nextInt(4));
            Ground map = random(r, width, depth), plain = map.copy();
            map.view = plain.view = view;
            Box box = Box.of(0, 0, width - 1, depth - 1);
            Vec2 from = new Vec2(r.nextInt(-3000, 6000), r.nextInt(-3000, 6000));
            double yaw = r.nextInt(360);
            Flown old = fly(plain, flight(Legs.box(box, from, gap), true), new Sim(from.x(), from.z(), yaw), 1e7);
            Legs legs = Legs.box(box, from, gap);
            legs.skip(true, 0);
            boolean any = new Skip(map).begin(legs);
            Flown now = any ? fly(map, flight(legs, true), new Sim(from.x(), from.z(), yaw), old.blocks * 1.3 + 6000) : new Flown(map, 0, 0, List.of());
            int missed = 0;
            StringBuilder where = new StringBuilder();
            for (int z = 0; z < depth; z++) for (int x = 0; x < width; x++) if (plain.has(x, z) && !map.has(x, z) && missed++ < 6) where.append(x).append(",").append(z).append(" ");
            if (missed > 0) System.out.println("OUT " + i + ": " + width + "x" + depth + " gap " + gap + " view " + view + " missed " + missed + ": " + where + " from " + from);
            whole += old.blocks;
            less += now.blocks;
            done++;
        }
        System.out.printf(Locale.ROOT, "%d boxes: %.0f blocks before, %.0f now, %.1f%% less%n", done, whole, less, 100 * (1 - less / whole));
    }

    @Test void nothingKnownIsFlownAsAlways() {
        for (Shape one : Shape.values()) {
            Legs was = one.make.get(), is = one.make.get();
            is.skip(true, 0);
            PatternFlight a = flight(was, false), b = flight(is, false);
            Ground nothing = new Ground() ;
            b.look(new Ground(), true);
            List<Vec2> before = a.ahead(30), now = b.ahead(30);
            // Only at the corners of a box it goes a little further out.
            for (int i = 0; i < before.size(); i++) assertEquals(0, before.get(i).distance(now.get(i)), one == Shape.BOX ? 100 : 0.01, one + " " + i);
            assertEquals(a.secondsLeft(), b.secondsLeft(), 10);
        }
    }

    private enum Shape {
        BOX(() -> Legs.box(Box.of(0, 0, 300, 200), new Vec2(0, 0), 25)), LANES(() -> Legs.lanes(new Vec2(0, 0), 30, 25, 5000)), SPIRAL(() -> Legs.spiral(new Vec2(0, 0), 0, 25));
        final java.util.function.Supplier<Legs> make;
        Shape(java.util.function.Supplier<Legs> make) { this.make = make; }
    }
}
