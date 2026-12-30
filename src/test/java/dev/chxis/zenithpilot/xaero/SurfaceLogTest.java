package dev.chxis.zenithpilot.xaero;

import dev.chxis.zenithpilot.core.WorldMap.Age;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static dev.chxis.zenithpilot.xaero.MadeUp.BLOCKS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurfaceLogTest {
    private static final long NOW = 1_760_000_000_000L;
    @TempDir Path folder;

    private SurfaceLog log() throws IOException { return new SurfaceLog(folder, 100, BLOCKS); }

    /** Everything after a point, the way Map Link asks for it. */
    static List<Unpack.Chunk> after(SurfaceLog log, String[] point, int most) throws IOException {
        List<Unpack.Chunk> all = new ArrayList<>();
        while (true) {
            var part = log.since(point[0], most);
            point[0] = part.next();
            if (part.length() == 0) return all;
            byte[] bytes = new byte[(int) part.length()];
            try (var in = new RandomAccessFile(part.file().toFile(), "r")) {
                in.seek(part.from());
                in.readFully(bytes);
            }
            all.addAll(Unpack.all(bytes));
        }
    }

    static void same(Surface is, Unpack.Chunk c) {
        int over = 0;
        for (int i = 0; i < 256; i++) {
            assertEquals(BLOCKS.name(is.state[i]), c.state[i]);
            assertEquals(is.height[i], c.height[i]);
            assertEquals(is.top[i], c.top[i]);
            assertEquals(is.light[i], c.light[i]);
            assertEquals(is.biomes[is.biome[i]], c.biome[i]);
            assertEquals(is.overs[i], c.over.get(i).size());
            for (Unpack.Layer l : c.over.get(i)) {
                assertEquals(is.over[over++], Surface.over(MadeUp.state(l.state()), l.opacity(), l.light()));
            }
        }
    }

    @Test void whatGoesInComesOut() throws IOException {
        SurfaceLog log = log();
        String[] point = {""};
        Surface a = MadeUp.land(-40, 70).read(false, 5), b = MadeUp.mess(3, 4, true, 1).read(true, 5);
        log.add("overworld", -40, 70, a, Age.NEW, NOW);
        log.add("the_nether", 3, 4, b, Age.OLD, NOW + 5);
        log.flush();
        var all = after(log, point, 1 << 20);
        assertEquals(2, all.size());
        same(a, all.get(0));
        same(b, all.get(1));
        assertEquals("the_nether", all.get(1).dimension);
        assertEquals(-40, all.get(0).x);
        assertEquals(70, all.get(0).z);
        assertEquals(NOW + 5, all.get(1).time);
        assertEquals(Age.OLD.ordinal(), all.get(1).age);
        assertTrue(after(log, point, 1 << 20).isEmpty());

        // The same again isn't news, another age is.
        log.add("overworld", -40, 70, a, Age.NEW, NOW + 100);
        log.flush();
        assertTrue(after(log, point, 1 << 20).isEmpty());
        log.add("overworld", -40, 70, null, Age.OLD, NOW + 100);
        log.flush();
        all = after(log, point, 1 << 20);
        assertEquals(1, all.size());
        assertNull(all.getFirst().state);
        log.close();
    }

    @Test void theOwnerGoesOnWhereHeLeftOff() throws IOException {
        SurfaceLog log = log();
        String[] point = {""};
        for (int i = 0; i < 300; i++) log.add("overworld", i, 0, MadeUp.land(i, 0).read(false, 0), Age.NEW, NOW + i);
        log.close();
        // In small parts, and with a restart in between.
        var first = log.since("", 1);
        assertTrue(first.length() > 0);
        point[0] = first.next();
        SurfaceLog again = log();
        again.add("overworld", 999, 0, MadeUp.land(999, 0).read(false, 0), Age.NEW, NOW);
        again.flush();
        List<Unpack.Chunk> rest = after(again, point, 1);
        assertEquals(300 - 32 + 1, rest.size());
        assertEquals(999, rest.getLast().x);
        again.close();
    }

    @Test void aPlaceInFilesThatAreGoneStartsOver() throws IOException {
        SurfaceLog log = log();
        String[] point = {"0123456789abcdef-5000"};
        log.add("overworld", 1, 1, MadeUp.land(1, 1).read(false, 0), Age.NEW, NOW);
        log.flush();
        assertEquals(1, after(log, point, 1 << 20).size());
        for (String odd : new String[]{"x", "../..", "-5", "0123456789abcdef-", point[0] + "9999"}) assertEquals(1, after(log, new String[]{odd}, 1 << 20).size());
        log.close();
    }

    @Test void aHalfWrittenEndCostsOnlyItself() throws IOException {
        SurfaceLog log = log();
        for (int i = 0; i < 3; i++) {
            log.add("overworld", i * 32, 0, MadeUp.land(i, 0).read(false, 0), Age.NEW, NOW);
            log.flush();
        }
        log.close();
        Path file = folder.resolve("000000000000000.log");
        byte[] bytes = Files.readAllBytes(file);
        Files.write(file, java.util.Arrays.copyOf(bytes, bytes.length - 40));
        String[] point = {""};
        SurfaceLog again = log();
        assertEquals(2, after(again, point, 1 << 20).size());
        again.add("overworld", 500, 0, MadeUp.land(5, 0).read(false, 0), Age.NEW, NOW);
        again.flush();
        var rest = after(again, point, 1 << 20);
        assertEquals(1, rest.size());
        assertEquals(500, rest.getFirst().x);
        again.close();
    }

    /** Files in the way of new ones, as a disk that can't be written. */
    @Test void aBrokenDiskOnlyDelays() throws IOException {
        SurfaceLog log = log();
        Path inTheWay = folder.resolve("000000000000000.log");
        Files.createDirectories(inTheWay);
        for (int i = 0; i < 50; i++) log.add("overworld", i, 0, MadeUp.land(i, 0).read(false, 0), Age.NEW, NOW);
        log.flush();
        log.add("overworld", 3, 0, null, Age.OLD, NOW + 1);
        log.flush();
        Files.delete(inTheWay);
        log.flush();
        var all = after(log, new String[]{""}, 1 << 20);
        assertEquals(50, all.size());
        var third = all.stream().filter(c -> c.x == 3).findFirst().orElseThrow();
        assertEquals(Age.OLD.ordinal(), third.age);
        assertNotNull(third.state);
        // More than fits in memory while it stays broken.
        SurfaceLog full = new SurfaceLog(folder.resolve("full"), 0, BLOCKS);
        Surface s = MadeUp.land(0, 0).read(false, 0);
        full.add("overworld", 0, 0, s, Age.NEW, NOW);
        full.flush();
        for (int i = 0; i < 20_000; i++) {
            full.add("overworld", i, 0, s, Age.NEW, NOW);
            if (i % 1000 == 0) full.flush();
        }
        full.close();
        log.close();
    }

    /** Another Java writes as fast as it can and is killed. */
    @Test void beingKilledCostsAtMostTheLastPiece() throws Exception {
        String[] point = {""};
        int last = -1, rounds = 6, all = 0;
        for (int round = 0; round < rounds; round++) {
            Process other = new ProcessBuilder(ProcessHandle.current().info().command().orElseThrow(), "-Xmx200m", "-cp", System.getProperty("java.class.path"),
                Writer.class.getName(), folder.toString(), String.valueOf(round * 1_000_000)).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            Path growing = folder;
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(40), before = size(growing);
            while (size(growing) < before + 200_000 && System.nanoTime() < until) Thread.sleep(7 + round);
            other.destroyForcibly().waitFor();
            SurfaceLog log = log();
            var got = after(log, point, 300_000);
            log.close();
            assertTrue(got.size() > 100, "only " + got.size());
            for (Unpack.Chunk c : got) {
                assertTrue(c.x > last, "in order and nothing twice");
                last = c.x;
            }
            assertEquals(got.size() - 1, got.getLast().x - got.getFirst().x, "no holes");
            all += got.size();
        }
        System.out.println("Killed " + rounds + " times, " + all + " chunks readable");
    }

    private static long size(Path folder) throws IOException {
        try (var files = Files.list(folder)) {
            return files.mapToLong(f -> f.toFile().length()).sum();
        }
    }

    static final class Writer {
        public static void main(String[] args) throws IOException {
            SurfaceLog log = new SurfaceLog(Path.of(args[0]), 100, BLOCKS);
            Surface[] some = new Surface[40];
            for (int i = 0; i < some.length; i++) some[i] = MadeUp.land(i, 0).read(false, 0);
            for (int i = Integer.parseInt(args[1]); ; i++) {
                log.add("overworld", i, 0, some[i % 40], Age.NEW, NOW);
                if (i % 7 == 6) log.flush();
            }
        }
    }

}
