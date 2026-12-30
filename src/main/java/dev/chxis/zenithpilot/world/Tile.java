package dev.chxis.zenithpilot.world;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * A square piece of the map, 256 by 256 colours. On level 1 a colour is 2 by 2 blocks, and each level up doubles that.
 * How old the chunks are is kept beside it, one byte per chunk, or per colour where a colour is bigger than a chunk.
 */
final class Tile {
    static final int SIDE = 256, FIRST = 1, LAST = 14;
    /** Signs that can be combined where one square stands for many chunks. OURS looks old only because we were near before. */
    static final byte NEW = 1, OLD = 2, OLD_1_12 = 4, OURS = 8;
    private static final int MAGIC = 0x5a504d31;
    private static final AtomicLong IDS = new AtomicLong(System.currentTimeMillis() * 1000);

    record Key(String dimension, int level, int x, int z) {
        Key parent() { return new Key(dimension, level + 1, x >> 1, z >> 1); }
        Path in(Path folder) {
            return folder.resolve(dimension).resolve(String.valueOf(level)).resolve((x >> 5) + "_" + (z >> 5)).resolve(x + "_" + z + ".map");
        }
    }

    final Key key;
    final byte[] colors = new byte[SIDE * SIDE];
    final byte[] ages;
    /** When each chunk was first seen, in units of 4 seconds, or 0. Only on level 1. */
    final int[] times;
    /** Goes up with each change. */
    int version, saved;
    /** Never used before, not even before a restart. */
    final long id = IDS.incrementAndGet();
    /** Whether the level above has yet to hear about a change. */
    boolean grown;

    Tile(Key key) {
        this.key = key;
        int side = ageSide(key.level());
        ages = new byte[side * side];
        times = key.level() == FIRST ? new int[side * side] : new int[0];
    }

    static int ageSide(int level) { return level >= 4 ? SIDE : 16 << level; }

    boolean dirty() { return version != saved; }

    void changed() {
        version++;
        grown = key.level() < LAST;
    }

    Tile copy() {
        Tile copy = new Tile(key);
        System.arraycopy(colors, 0, copy.colors, 0, colors.length);
        System.arraycopy(ages, 0, copy.ages, 0, ages.length);
        System.arraycopy(times, 0, copy.times, 0, times.length);
        copy.version = version;
        return copy;
    }

    /** Draws a tile of the level below into its quarter of this one. */
    void take(Tile child) {
        int left = (child.key.x() & 1) * SIDE / 2, top = (child.key.z() & 1) * SIDE / 2;
        for (int z = 0; z < SIDE / 2; z++) for (int x = 0; x < SIDE / 2; x++) {
            int from = z * 2 * SIDE + x * 2;
            colors[(top + z) * SIDE + left + x] = MapColors.mix(child.colors[from], child.colors[from + 1], child.colors[from + SIDE], child.colors[from + SIDE + 1]);
        }
        int side = ageSide(key.level()), below = ageSide(child.key.level());
        left = (child.key.x() & 1) * side / 2;
        top = (child.key.z() & 1) * side / 2;
        // Up to level 4 each chunk keeps its own square. From there on four become one.
        int step = below * 2 / side;
        for (int z = 0; z < side / 2; z++) for (int x = 0; x < side / 2; x++) {
            int all = 0;
            for (int dz = 0; dz < step; dz++) for (int dx = 0; dx < step; dx++) all |= child.ages[(z * step + dz) * below + x * step + dx];
            if ((all & OURS) != 0) all = all & ~OURS | NEW;
            ages[(top + z) * side + left + x] = (byte) all;
        }
        changed();
    }

    byte[] bytes() throws IOException {
        var packed = new ByteArrayOutputStream();
        var deflater = new Deflater(Deflater.BEST_COMPRESSION);
        CRC32 sum = new CRC32();
        try (var out = new DeflaterOutputStream(packed, deflater)) {
            byte[] late = lateTimes();
            for (byte[] part : new byte[][]{colors, ages, late}) {
                out.write(part);
                sum.update(part);
            }
        } finally {
            deflater.end();
        }
        var bytes = new ByteArrayOutputStream(packed.size() + 8);
        var out = new DataOutputStream(bytes);
        out.writeInt(MAGIC);
        out.writeInt((int) sum.getValue());
        packed.writeTo(out);
        return bytes.toByteArray();
    }

    /** All first bytes, then all second bytes and so on, which packs much better. */
    private byte[] lateTimes() {
        byte[] bytes = new byte[times.length * 4];
        for (int i = 0; i < times.length; i++) for (int b = 0; b < 4; b++) bytes[b * times.length + i] = (byte) (times[i] >> b * 8);
        return bytes;
    }

    static Tile read(Key key, byte[] bytes) throws IOException {
        Tile tile = new Tile(key);
        var in = new DataInputStream(new ByteArrayInputStream(bytes));
        if (in.readInt() != MAGIC) throw new IOException("Not a map tile");
        int expected = in.readInt();
        byte[] late = new byte[tile.times.length * 4];
        CRC32 sum = new CRC32();
        try (var unpacked = new DataInputStream(new InflaterInputStream(in))) {
            for (byte[] part : new byte[][]{tile.colors, tile.ages, late}) {
                unpacked.readFully(part);
                sum.update(part);
            }
        }
        if ((int) sum.getValue() != expected) throw new IOException("Damaged map tile");
        for (int i = 0; i < late.length; i++) tile.times[i % tile.times.length] |= (late[i] & 255) << i / tile.times.length * 8;
        return tile;
    }
}
