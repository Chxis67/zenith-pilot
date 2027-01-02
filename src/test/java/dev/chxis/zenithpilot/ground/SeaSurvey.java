package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.zip.InflaterInputStream;

/** Caves below real seas, cut out of a server's world: how many of them it gets up from. */
@EnabledIfSystemProperty(named = "seas", matches = ".+")
class SeaSurvey {
    private static final int WIDE = 30, LOW = -64, HIGH = 164;

    private record Land(int x, int y, int z, byte[] kinds) implements Blocks {
        static Land read(Path file) throws Exception {
            byte[] all = Files.readAllBytes(file);
            var b = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
            return new Land(b.getInt(), b.getInt(), b.getInt(), new InflaterInputStream(new ByteArrayInputStream(all, 12, all.length - 12)).readAllBytes());
        }

        @Override public Kind at(int ax, int ay, int az) {
            int dx = ax - x + WIDE, dz = az - z + WIDE, dy = ay - LOW, n = 2 * WIDE + 1;
            if (dx < 0 || dz < 0 || dx >= n || dz >= n) return Kind.UNKNOWN;
            return dy < 0 ? Kind.PART : dy >= HIGH ? Kind.AIR : Kind.values()[kinds[(dx * n + dz) * HIGH + dy]];
        }

        @Override public int top(int ax, int az) {
            if (Math.abs(ax - x) > WIDE || Math.abs(az - z) > WIDE) return Integer.MIN_VALUE;
            int up = LOW + HIGH;
            while (at(ax, up - 1, az) == Kind.AIR) up--;
            return up;
        }
    }

    @Test void upFromThere() throws Exception {
        Map<String, Integer> ends = new TreeMap<>();
        try (var files = Files.list(Path.of(System.getProperty("seas")))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".bin")).sorted().toList()) {
                Land land = Land.read(file);
                World w = new World(land, new Random(1));
                w.falls = w.sea = true;
                w.bag.put(Stuff.OBSIDIAN, 34);
                w.delay = 2;
                w.stand(land.x + 0.5, land.y, land.z + 0.5);
                for (int i = 0; i < 10; i++) w.run(Act.look(0, 0));
                Cell door = Walk.feet(w);
                SeaUp s = new SeaUp(door, c -> true, 6);
                int t = 0;
                long slowest = 0;
                String how;
                try {
                    for (; t < 30_000 && s.state() == SeaUp.State.WORKING; t++) {
                        long from = System.nanoTime();
                        var act = s.tick(w, true, new SeaUp.Now(w.breath, true, true, false, false, SeaUp.Hearts.NONE));
                        slowest = Math.max(slowest, (System.nanoTime() - from) / 1_000_000);
                        w.run(act);
                    }
                    how = s.state() + " " + s.why();
                } catch (RuntimeException e) {
                    how = "wrong: " + e.getMessage().replaceAll("-?[0-9.]+", "#");
                }
                ends.merge(how, 1, Integer::sum);
                System.out.println("survey " + file.getFileName() + " from " + land.x + " " + land.y + " " + land.z + ": " + how + " after " + t + " ticks at Y " + Math.round(w.y) + ", least breath " + w.least + ", slowest tick " + slowest + " ms");
            }
        }
        ends.forEach((k, v) -> System.out.println("survey: " + v + " x " + k));
    }
}
