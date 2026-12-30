package dev.chxis.zenithpilot.xaero;

import dev.chxis.zenithpilot.core.WorldMap.Age;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.ChunkSection;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** How much time, memory and disk a flight takes: 30 blocks a second with 8 chunks to each side. Arguments: folder, minutes to fly. */
public final class LongFlight {
    public static void main(String[] args) throws IOException {
        Path folder = Files.createTempDirectory(Path.of(args[0]), "flight");
        int wide = 17, chunks = (int) (Integer.parseInt(args[1]) * 60 * 30 / 16.0 * wide), perFlush = 20 * 30 / 16 * wide;
        SurfaceLog log = new SurfaceLog(folder, 4000, MadeUp.BLOCKS);
        long[] reading = new long[chunks];
        long packing = 0, longest = 0;
        for (int i = 0; i < chunks; i++) {
            MadeUp.Chunk c = MadeUp.land(100_000 + i / wide, 5000 + i % wide);
            ChunkSection[] sections = c.sections();
            var light = c.lights();
            long t = System.nanoTime();
            Surface s = SurfaceReader.read(sections, light, -4, c.x, c.z, false, 77, MadeUp.BLOCKS, b -> MadeUp.BIOMES[b]);
            reading[i] = System.nanoTime() - t;
            log.add("overworld", c.x, c.z, s, Age.NEW, 1_760_000_000_000L + i * 31L);
            if (i % perFlush == perFlush - 1) {
                t = System.nanoTime();
                log.flush();
                packing += t = System.nanoTime() - t;
                longest = Math.max(longest, t);
            }
        }
        log.flush();
        long bytes = 0;
        try (var files = Files.list(folder)) {
            for (Path f : files.toList()) bytes += Files.size(f);
        }
        System.gc();
        long heap = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        long[] late = Arrays.copyOfRange(reading, chunks / 2, chunks);
        Arrays.sort(late);
        System.out.printf("%d chunks. Reading one: %.0f us in the middle, %.0f us for 99 of 100, %.1f ms the longest%n", chunks, late[late.length / 2] / 1e3, late[late.length * 99 / 100] / 1e3, late[late.length - 1] / 1e6);
        System.out.printf("Packing %d chunks and writing: %.0f ms, %.0f ms the longest%n", perFlush, packing / 1e6 / (chunks / perFlush), longest / 1e6);
        System.out.printf("%d bytes a chunk, %.1f MB an hour. Heap with everything: %.1f MB%n", bytes / chunks, bytes / 1e6 / Integer.parseInt(args[1]) * 60, heap / 1e6);
        log.close();
    }
}
