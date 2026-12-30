package dev.chxis.zenithpilot.xaero;

import dev.chxis.zenithpilot.core.WorldMap.Age;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * Chunks from one region of 32 by 32, as bytes. Map Link reads this (BotPack), so a change here needs a new version number.
 *
 * <pre>
 * int magic, int length, int crc32, and then that many bytes:
 *   byte version, UTF dimension, int region x, int region z, and deflated:
 *     int data version of the game, number of chunks
 *     block states: how many, and the name of each. Biomes: the same
 *     each chunk: short x &lt;&lt; 5 | z in the region, byte age | 128 if it has pixels, long time in ms
 *     and for all chunks with pixels, 256 at a time by x &lt;&lt; 4 | z, one after the other:
 *       states, heights, tops, light (byte), biomes, layers over it
 *       and for each layer: state, byte opacity | light &lt;&lt; 4
 * </pre>
 * Numbers are 7 bits to a byte, lowest first. Heights are the difference from the column to the west (north for x 0) and tops from the height,
 * with the sign in the lowest bit.
 */
final class Pack {
    static final int MAGIC = 0x5a505831, HEADER = 12, VERSION = 1, PIXELS = 128;
    /** 1.21.4, for bringing block names up to date. */
    static final int DATA_VERSION = 4189;

    /** @param surface null when only the age is known */
    record Chunk(int x, int z, Surface surface, Age age, long time) {
        int place() { return (x & 31) << 5 | z & 31; }
    }

    private Pack() { }

    static ByteBuffer write(String dimension, int rx, int rz, List<Chunk> chunks, XaeroBlocks blocks) throws IOException {
        var bytes = new ByteArrayOutputStream(1 << 14);
        var head = new DataOutputStream(bytes);
        for (int i = 0; i < 3; i++) head.writeInt(0);
        head.writeByte(VERSION);
        head.writeUTF(dimension);
        head.writeInt(rx);
        head.writeInt(rz);
        Deflater deflater = new Deflater(6);
        try (var out = new DataOutputStream(new DeflaterOutputStream(bytes, deflater, 1 << 13))) {
            body(out, chunks, blocks);
        } finally {
            deflater.end();
        }
        ByteBuffer all = ByteBuffer.wrap(bytes.toByteArray());
        CRC32 sum = new CRC32();
        sum.update(all.array(), HEADER, all.capacity() - HEADER);
        return all.putInt(0, MAGIC).putInt(4, all.capacity() - HEADER).putInt(8, (int) sum.getValue());
    }

    private static void body(DataOutputStream out, List<Chunk> chunks, XaeroBlocks blocks) throws IOException {
        List<Surface> surfaces = chunks.stream().map(Chunk::surface).filter(s -> s != null).toList();
        Map<Integer, Integer> states = new LinkedHashMap<>();
        Map<String, Integer> biomes = new LinkedHashMap<>();
        for (Surface s : surfaces) {
            for (char state : s.state) states.putIfAbsent((int) state, states.size());
            for (int over : s.over) states.putIfAbsent(over & 0xffff, states.size());
            for (String biome : s.biomes) biomes.putIfAbsent(biome, biomes.size());
        }
        out.writeInt(DATA_VERSION);
        number(out, chunks.size());
        number(out, states.size());
        for (int state : states.keySet()) out.writeUTF(blocks.name(state));
        number(out, biomes.size());
        for (String biome : biomes.keySet()) out.writeUTF(biome);
        for (Chunk c : chunks) {
            out.writeShort(c.place());
            out.writeByte(c.age().ordinal() | (c.surface() == null ? 0 : PIXELS));
            out.writeLong(c.time());
        }
        for (Surface s : surfaces) for (char state : s.state) number(out, states.get((int) state));
        for (Surface s : surfaces) for (int i = 0; i < 256; i++) signed(out, s.height[i] - (i == 0 ? 0 : s.height[i < 16 ? i - 1 : i - 16]));
        for (Surface s : surfaces) for (int i = 0; i < 256; i++) signed(out, s.top[i] - s.height[i]);
        for (Surface s : surfaces) out.write(s.light);
        for (Surface s : surfaces) for (byte b : s.biome) number(out, biomes.get(s.biomes[b]));
        for (Surface s : surfaces) out.write(s.overs);
        for (Surface s : surfaces) for (int over : s.over) number(out, states.get(over & 0xffff));
        for (Surface s : surfaces) for (int over : s.over) out.writeByte(over >> 16);
    }

    private static void signed(DataOutputStream out, int n) throws IOException { number(out, n << 1 ^ n >> 31); }

    private static void number(DataOutputStream out, int n) throws IOException {
        for (; (n & ~127) != 0; n >>>= 7) out.writeByte(n & 127 | 128);
        out.writeByte(n);
    }
}
