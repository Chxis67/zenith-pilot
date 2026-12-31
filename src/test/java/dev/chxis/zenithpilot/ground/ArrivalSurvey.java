package dev.chxis.zenithpilot.ground;

import dev.chxis.zenithpilot.fly.Kinds;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/** Portals a real server made, saved with the blocks around them: which of them are closed in, and which of those it gets open. */
@EnabledIfSystemProperty(named = "arrivals", matches = ".+")
class ArrivalSurvey {
    private record Land(int x, int y, int z, int wide, int high, short[] states) implements Blocks {
        static Land read(Path file) throws Exception {
            var b = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
            int x = b.getInt(), y = b.getInt(), z = b.getInt(), wide = b.getInt(), high = b.getInt();
            short[] all = new short[b.remaining() / 2];
            b.asShortBuffer().get(all);
            return new Land(x, y, z, wide, high, all);
        }

        @Override public Kind at(int ax, int ay, int az) {
            int dx = ax - x + wide, dy = ay - y + high, dz = az - z + wide, n = 2 * wide + 1;
            return dx < 0 || dy < 0 || dz < 0 || dx >= n || dz >= n || dy > 2 * high ? Kind.UNKNOWN : Kinds.of(states[(dy * n + dz) * n + dx]);
        }

        @Override public int top(int ax, int az) {
            for (int up = y + high; up >= y - high; up--) if (at(ax, up, az) != Kind.AIR) return up + 1;
            return y - high;
        }
    }

    @Test void whatIsThere() throws Exception {
        Map<String, Integer> first = new TreeMap<>(), ends = new TreeMap<>();
        try (var files = Files.list(Path.of(System.getProperty("arrivals")))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".bin")).sorted().toList()) {
                String name = file.getFileName().toString(), world = name.substring(0, name.indexOf('-'));
                Land land = Land.read(file);
                Cell at = new Cell(land.x, land.y, land.z);
                if (land.at(at) != Kind.PORTAL) {
                    first.merge(world + ", no portal there", 1, Integer::sum);
                    continue;
                }
                while (land.at(at.up(-1)) == Kind.PORTAL) at = at.up(-1);
                // The account can come out in either half.
                for (Side s : Side.FLAT) if (land.at(at.to(s)) == Kind.PORTAL) look(land, at.to(s), world, name, first, ends);
                look(land, at, world, name, first, ends);
            }
        }
        first.forEach((k, v) -> System.out.println("survey: " + v + " x " + k));
        ends.forEach((k, v) -> System.out.println("survey opened: " + v + " x " + k));
    }

    private static void look(Land land, Cell feet, String world, String name, Map<String, Integer> first, Map<String, Integer> ends) {
        boolean sky = world.equals("overworld");
        World w = new World(land, new Random(1));
        w.quick = 2;
        w.stand(feet.middleX(), feet.y(), feet.middleZ());
        w.frame = Frame.burning(w, feet, 6);
        var v = Arrival.judge(w, feet, sky, List.of(), c -> false);
        if (sky) System.out.println("survey where: " + name + " y " + feet.y() + ", " + v.how() + (v.sea() ? " sea" : "") + ", " + above(land, feet));
        first.merge(world + ", " + v.how() + " " + v.why() + (v.how() == Arrival.How.GOOD || sky ? "" : v.out() == null ? ", no way back in" : ", can go back"), 1, Integer::sum);
        if (!Walk.exits(w, feet).isEmpty()) {
            if (v.how() != Arrival.How.GOOD) back(w, v.out(), world, name, ends);
            return;
        }
        var way = WayOut.find(w, feet);
        String how = way == null ? "nothing" : "digs " + way.dig().size() + (way.floor() == null ? "" : " and puts one on " + w.at(way.floor()));
        String end;
        try {
            WayOut o = new WayOut(6);
            for (int i = 0; i < 20; i++) w.run(Act.still(w));
            for (int t = 0; t < 2000 && o.state() == WayOut.State.WORKING; t++) w.run(o.tick(w));
            var after = Arrival.judge(w, feet, sky, List.of(), c -> false);
            end = o.state() + " " + o.why() + ", then " + after.how() + " " + after.why();
            if (after.how() != Arrival.How.GOOD) back(w, after.out(), world, name, ends);
        } catch (RuntimeException | Error e) { end = "THREW " + e; }
        ends.merge(world + ": " + how + ": " + end, 1, Integer::sum);
        System.out.println("survey closed in: " + name + " " + feet + " " + how + ": " + end);
        if (!end.startsWith("DONE")) draw(land, feet);
    }

    /** The top above it and around it, as height over the portal and what it is there. */
    private static String above(Land b, Cell feet) {
        var all = new StringBuilder();
        for (int[] d : new int[][]{{0, 0}, {-20, 0}, {20, 0}, {0, -20}, {0, 20}}) {
            int y = b.top(feet.x() + d[0], feet.z() + d[1]) - 1;
            all.append(y - feet.y()).append(' ').append(b.at(feet.x() + d[0], y, feet.z() + d[1])).append(y == b.y + b.high ? " (more)" : "").append(", ");
        }
        return all.toString();
    }

    /** Steps out and in again, like on the way back from a bad place. */
    private static void back(World w, Cell aside, String world, String name, Map<String, Integer> ends) {
        String end = "no place beside it";
        if (aside != null) try {
            boolean wet = false;
            for (int i = 0; i < 20; i++) w.run(Act.still(w));
            StepOut out = new StepOut(aside);
            for (int t = 0; t < 600 && !out.done() && !out.failed(); t++) {
                w.run(out.tick(w));
                wet |= Walk.inTrouble(w);
            }
            Builder b = new Builder(w.frame, true, 6, 2);
            for (int t = 0; t < 600; t++) {
                w.run(b.tick(w, true));
                wet |= Walk.inTrouble(w);
            }
            end = !out.done() ? "doesn't get out" : w.at(Walk.feet(w)) != Kind.PORTAL ? "doesn't get in again: " + b.why() : wet ? "touches lava, fire or water" : "fine";
        } catch (RuntimeException | Error e) { end = "THREW " + e; }
        ends.merge(world + " and back: " + end, 1, Integer::sum);
        if (end.equals("fine")) return;
        System.out.println("survey back: " + name + " " + end);
        draw(w, Walk.feet(w));
    }

    /** From above, layer by layer. */
    private static void draw(Blocks b, Cell c) {
        for (int up = 3; up >= -2; up--) {
            System.out.println("  y " + (c.y() + up));
            for (int dz = -3; dz <= 3; dz++) {
                var line = new StringBuilder("   ");
                for (int dx = -3; dx <= 3; dx++) line.append(String.format("%-9s", b.at(c.add(dx, up, dz)) == Kind.AIR ? "." : b.at(c.add(dx, up, dz)).name()));
                System.out.println(line);
            }
        }
    }
}
