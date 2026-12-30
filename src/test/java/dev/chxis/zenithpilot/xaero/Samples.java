package dev.chxis.zenithpilot.xaero;

import dev.chxis.zenithpilot.core.WorldMap.Age;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.DeflaterOutputStream;

/**
 * Made-up chunks as they are (blocks.bin) and as the bot keeps them (pieces.bin), so Map Link can test that the real Xaero
 * makes the same of the first. And the names of all block states, by number. Arguments: folder, chunks of each kind.
 */
public final class Samples {
    public static void main(String[] args) throws IOException {
        Path folder = Files.createDirectories(Path.of(args[0]));
        int each = Integer.parseInt(args[1]);
        List<String> names = new ArrayList<>();
        for (int i = 0; i < MadeUp.BLOCKS.states(); i++) names.add(MadeUp.BLOCKS.name(i));
        Files.write(folder.resolve("names.txt"), names);
        long seed = -3344556677L;
        Path logs = Files.createTempDirectory(folder, "log");
        SurfaceLog log = new SurfaceLog(logs, 1000, MadeUp.BLOCKS);
        try (var out = new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(Files.newOutputStream(folder.resolve("blocks.bin")))))) {
            out.writeInt(each * 3);
            for (int i = 0; i < each * 3; i++) {
                boolean nether = i % 3 == 2;
                MadeUp.Chunk c = i % 3 == 0 ? MadeUp.land(i - 40, 7 - i) : MadeUp.mess(i - 40, 7 - i, nether, i);
                out.writeInt(c.x);
                out.writeInt(c.z);
                out.writeInt(c.minSection);
                out.writeInt(c.blocks.length);
                out.writeBoolean(nether);
                out.writeLong(seed);
                Map<Integer, Integer> palette = new LinkedHashMap<>();
                for (int[] s : c.blocks) for (int b : s) palette.putIfAbsent(b, palette.size());
                out.writeInt(palette.size());
                for (int b : palette.keySet()) out.writeUTF(MadeUp.BLOCKS.name(b));
                for (int[] s : c.blocks) for (int b : s) out.writeShort(palette.get(b));
                for (int[] s : c.biomes) for (int b : s) out.writeUTF(MadeUp.BIOMES[b]);
                for (byte[] l : c.light) out.write(l == null ? new byte[2048] : l);
                log.add(nether ? "the_nether" : "overworld", c.x, c.z, c.read(nether, seed), Age.values()[1 + i % 3], 1_760_000_000_000L + i);
            }
        }
        log.close();
        try (var files = Files.list(logs); var out = Files.newOutputStream(folder.resolve("pieces.bin"))) {
            for (Path f : files.filter(f -> f.toString().endsWith(".log")).sorted().toList()) out.write(Files.readAllBytes(f));
        }
    }
}
