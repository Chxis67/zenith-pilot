package dev.chxis.zenithpilot.nether;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.zip.GZIPInputStream;

/** The real land the simulated bot flies through, of which it only gets to see what has loaded. Rock all around. */
final class Terrain {
    static final int AIR = 0, SOLID = 1, SOFT = 2, LAVA = 3;
    static final String[] BIOMES = {"wastes", "soul sand", "crimson", "warped", "basalt", "other"};

    interface Blocks { int at(int x, int y, int z); }

    /** A bit for each block, as {@link Land} has them. Solid is what stops a player, light what is only in the way. */
    record Piece(long[] solid, long[] light, long[] lava, int biome) {
        /** All its lava is sources. */
        Land.Blocks blocks() {
            if (light == NONE && lava == NONE) return new Land.Blocks(solid, NONE, NONE, NONE);
            long[] blocked = solid.clone();
            for (int i = 0; i < blocked.length; i++) blocked[i] |= light[i] | lava[i];
            return new Land.Blocks(blocked, lava, lava, light);
        }
    }

    private static final long[] NONE = new long[Land.LONGS], ALL = new long[Land.LONGS];
    static { Arrays.fill(ALL, -1); }
    private static final Piece ROCK = new Piece(ALL, NONE, NONE, 5);

    final int x, z, width, length;
    private final Piece[] pieces;

    private Terrain(int x, int z, int width, int length) {
        this.x = x;
        this.z = z;
        this.width = width;
        this.length = length;
        pieces = new Piece[width * length];
        springs = new int[width * length][];
    }

    Piece at(int cx, int cz) {
        int a = cx - x, b = cz - z;
        return a < 0 || b < 0 || a >= width || b >= length ? ROCK : pieces[b * width + a];
    }

    boolean is(long[] bits, int x, int y, int z) { return (bits[((z & 15) * 16 + (x & 15)) * 2 + (y >> 6)] >>> y & 1) != 0; }

    int block(int x, int y, int z) {
        if (y < 0 || y >= Land.HEIGHT) return y < 0 ? SOLID : AIR;
        Piece p = at(x >> 4, z >> 4);
        return is(p.lava, x, y, z) ? LAVA : is(p.solid, x, y, z) ? SOLID : is(p.light, x, y, z) ? SOFT : AIR;
    }

    private final int[][] springs;

    /** Lava of a chunk that is held by nothing but air: z, x and y in 4, 4 and 7 bits. */
    int[] springs(int cx, int cz) {
        int a = cx - x, b = cz - z;
        if (a < 0 || b < 0 || a >= width || b >= length) return new int[0];
        int[] found = springs[b * width + a];
        if (found != null) return found;
        Piece p = pieces[b * width + a];
        found = new int[8];
        int n = 0;
        for (int i = 0; i < 256; i++) for (int half = 0; half < 2; half++) for (long left = p.lava[i * 2 + half]; left != 0; left &= left - 1) {
            int bx = cx * 16 + (i & 15), bz = cz * 16 + (i >> 4), y = half * 64 + Long.numberOfTrailingZeros(left);
            if (!airy(bx, y - 1, bz) && !airy(bx + 1, y, bz) && !airy(bx - 1, y, bz) && !airy(bx, y, bz + 1) && !airy(bx, y, bz - 1)) continue;
            if (n == found.length) found = Arrays.copyOf(found, n * 2);
            found[n++] = i << 7 | y;
        }
        return springs[b * width + a] = Arrays.copyOf(found, n);
    }

    private boolean airy(int x, int y, int z) { int kind = block(x, y, z); return kind == AIR || kind == SOFT; }

    /**
     * More springs than the game makes, by its own rule: rock above and on all other sides but one, which is air. In the strips there
     * is about one for every 9 chunks, and 5 tries here make as many.
     */
    int moreSprings(int times) {
        int made = 0;
        var random = new Random(times);
        for (int i = 0; i < pieces.length; i++) for (int n = (times - 1) * 5; n > 0; n--) {
            int bx = (x + i % width) * 16 + random.nextInt(16), bz = (z + i / width) * 16 + random.nextInt(16), y = 4 + random.nextInt(120);
            int here = block(bx, y, bz);
            if (here != AIR && here != SOLID || block(bx, y + 1, bz) != SOLID) continue;
            int rock = 0, air = 0;
            for (int k = 0; k < 5; k++) {
                int kind = block(bx + (k == 0 ? 1 : k == 1 ? -1 : 0), y - (k == 4 ? 1 : 0), bz + (k == 2 ? 1 : k == 3 ? -1 : 0));
                if (kind == SOLID) rock++;
                else if (kind == AIR) air++;
            }
            if (rock != 4 || air != 1) continue;
            Piece p = pieces[i];
            // In the arrays of the chunk itself, or there would be no room for them all.
            long[] lava = p.lava == NONE ? new long[Land.LONGS] : p.lava;
            int at = ((bz & 15) * 16 + (bx & 15)) * 2 + (y >> 6);
            p.solid[at] &= ~(1L << y);
            lava[at] |= 1L << y;
            pieces[i] = new Piece(p.solid, p.light, lava, p.biome);
            made++;
        }
        return made;
    }

    /** The largest connected room, in the same cells the search uses: a bit for each one that belongs to it. */
    private long[] room;

    private int cell(int cx, int cy, int cz) { return (cz * width * 4 + cx) * 32 + cy; }
    private boolean inRoom(int i) { return (room[i >> 6] >>> i & 1) != 0; }

    /** Whether one can fly from most other places to near this one. */
    boolean reachable(double x, double z, double near) {
        int cx = (int) Math.floor(x / 4) - this.x * 4, cz = (int) Math.floor(z / 4) - this.z * 4, r = (int) (near / 4) + 1;
        for (int c = Math.max(0, cz - r); c <= Math.min(length * 4 - 1, cz + r); c++) for (int a = Math.max(0, cx - r); a <= Math.min(width * 4 - 1, cx + r); a++) {
            double dx = (a + this.x * 4) * 4 + 2 - x, dz = (c + this.z * 4) * 4 + 2 - z;
            if (dx * dx + dz * dz > near * near) continue;
            for (int y = 1; y < 31; y++) if (inRoom(cell(a, y, c))) return true;
        }
        return false;
    }

    boolean inRoom(double x, double y, double z) { return inRoom(cell((int) Math.floor(x / 4) - this.x * 4, (int) y / 4, (int) Math.floor(z / 4) - this.z * 4)); }

    Terrain findRoom() {
        int wide = width * 4, along = length * 4, all = wide * along * 32;
        int[] free = new int[wide * along];
        Land land = new Land();
        for (int i = 0; i < pieces.length; i++) {
            land.came(0, 0, pieces[i].blocks());
            int[] cells = land.seen(0, 0).free;
            for (int k = 0; k < 16; k++) free[(i / width * 4 + k / 4) * wide + i % width * 4 + k % 4] = cells[k] & 0x7FFFFFFE;
        }
        long[] done = new long[all / 64 + 1];
        int most = 0;
        for (int tries = 0, seed = all / 2; tries < 2000; tries++, seed = (int) ((seed + 7_654_321L) % all)) {
            if ((free[seed >> 5] >>> seed & 1) == 0 || (done[seed >> 6] >>> seed & 1) != 0) continue;
            long[] found = new long[done.length];
            int[] queue = new int[1 << 16];
            int tail = 0, count = 0;
            queue[tail++] = seed;
            found[seed >> 6] |= 1L << seed;
            while (count < tail) {
                int u = queue[count++], cy = u & 31, cx = (u >> 5) % wide, cz = (u >> 5) / wide;
                for (int k = 0; k < 6; k++) {
                    int a = cx + (k == 0 ? 1 : k == 1 ? -1 : 0), b = cy + (k == 2 ? 1 : k == 3 ? -1 : 0), c = cz + (k == 4 ? 1 : k == 5 ? -1 : 0);
                    if (a < 0 || c < 0 || b < 0 || a >= wide || c >= along || b > 31) continue;
                    int v = cell(a, b, c);
                    if ((free[v >> 5] >>> v & 1) == 0 || (found[v >> 6] >>> v & 1) != 0) continue;
                    found[v >> 6] |= 1L << v;
                    if (tail == queue.length) queue = Arrays.copyOf(queue, tail * 2);
                    queue[tail++] = v;
                }
            }
            for (int i = 0; i < done.length; i++) done[i] |= found[i];
            if (count <= most) continue;
            most = count;
            room = found;
        }
        return this;
    }

    /** The same land with a wall of rock around a place, from the bottom to the top, and maybe one door in it at this angle. */
    Terrain walled(double x, double z, double from, double thick, double door) {
        Terrain t = new Terrain(this.x, this.z, width, length);
        double to = from + thick;
        for (int i = 0; i < pieces.length; i++) {
            int cx = (this.x + i % width) * 16, cz = (this.z + i / width) * 16;
            Piece p = t.pieces[i] = pieces[i];
            if (cx > x + to || cx + 16 < x - to || cz > z + to || cz + 16 < z - to) continue;
            long[] solid = p.solid.clone(), light = p.light.clone(), lava = p.lava.clone();
            for (int k = 0; k < 256; k++) {
                double dx = cx + (k & 15) + 0.5 - x, dz = cz + (k >> 4) + 0.5 - z, d = Math.hypot(dx, dz);
                // The door is 13 blocks wide.
                double along = dx * Math.cos(door) + dz * Math.sin(door), aside = dz * Math.cos(door) - dx * Math.sin(door);
                if (d < from || d > to || along > 0 && Math.abs(aside) < 6.5) continue;
                for (int half = 0; half < 2; half++) {
                    solid[k * 2 + half] = -1;
                    light[k * 2 + half] = lava[k * 2 + half] = 0;
                }
            }
            t.pieces[i] = new Piece(solid, light, lava, p.biome);
        }
        return t;
    }

    /** Whether one can fly from near a place to another, in the cells of the search. */
    boolean leads(double x, double z, double near, double toX, double toY, double toZ) {
        int wide = width * 4, along = length * 4;
        int[][] cells = new int[pieces.length][];
        long[] been = new long[wide * along * 32 / 64 + 1];
        int[] queue = new int[1 << 16];
        int tail = 0, end = cell((int) Math.floor(toX / 4) - this.x * 4, (int) toY / 4, (int) Math.floor(toZ / 4) - this.z * 4);
        int cx = (int) Math.floor(x / 4) - this.x * 4, cz = (int) Math.floor(z / 4) - this.z * 4, r = (int) (near / 4) + 1;
        for (int c = Math.max(0, cz - r); c <= Math.min(along - 1, cz + r); c++) for (int a = Math.max(0, cx - r); a <= Math.min(wide - 1, cx + r); a++) {
            if (Math.hypot((a + this.x * 4) * 4 + 2 - x, (c + this.z * 4) * 4 + 2 - z) > near) continue;
            for (int y = 1; y < 31; y++) {
                int u = cell(a, y, c);
                if (!free(cells, a, y, c)) continue;
                been[u >> 6] |= 1L << u;
                queue[tail++] = u;
            }
        }
        for (int head = 0; head < tail; head++) {
            int u = queue[head], uy = u & 31, ux = (u >> 5) % wide, uz = (u >> 5) / wide;
            if (u == end) return true;
            for (int k = 0; k < 6; k++) {
                int a = ux + (k == 0 ? 1 : k == 1 ? -1 : 0), b = uy + (k == 2 ? 1 : k == 3 ? -1 : 0), c = uz + (k == 4 ? 1 : k == 5 ? -1 : 0);
                if (a < 0 || c < 0 || b < 1 || a >= wide || c >= along || b > 30) continue;
                int v = cell(a, b, c);
                if ((been[v >> 6] >>> v & 1) != 0 || !free(cells, a, b, c)) continue;
                been[v >> 6] |= 1L << v;
                if (tail == queue.length) queue = Arrays.copyOf(queue, tail * 2);
                queue[tail++] = v;
            }
        }
        return false;
    }

    private boolean free(int[][] cells, int a, int y, int c) {
        int i = c / 4 * width + a / 4;
        if (cells[i] == null) {
            Land land = new Land();
            land.came(0, 0, pieces[i].blocks());
            cells[i] = land.seen(0, 0).free;
        }
        return (cells[i][(c & 3) * 4 + (a & 3)] >>> y & 1) != 0;
    }

    static Terrain made(int chunksWide, int chunksLong, Blocks blocks) {
        Terrain t = new Terrain(0, 0, chunksWide, chunksLong);
        for (int i = 0; i < t.pieces.length; i++) {
            int cx = i % chunksWide * 16, cz = i / chunksWide * 16;
            t.pieces[i] = piece((x, y, z) -> blocks.at(cx + x, y, cz + z), 5);
        }
        return t;
    }

    /** Up and down, pillars from the ground to the roof, lava lakes and vines. Hard to fly through, and always the same. */
    static Terrain caves(long seed) {
        Random r = new Random(seed);
        List<List<double[]>> pillars = new ArrayList<>();
        for (int z = 0; z < 1280; z++) pillars.add(new ArrayList<>());
        for (int i = 0; i < 90; i++) {
            double[] p = {r.nextInt(256), 40 + r.nextInt(1200), 3 + r.nextInt(12)};
            for (int z = (int) Math.max(0, p[1] - p[2]); z < p[1] + p[2] && z < 1280; z++) pillars.get(z).add(p);
        }
        double a = r.nextDouble() * 6, b = r.nextDouble() * 6;
        return Terrain.made(16, 80, (x, y, z) -> {
            if (y < 5 || y > 122) return Terrain.SOLID;
            double floor = 34 + 14 * Math.sin(x / 23.0 + a) * Math.cos(z / 31.0), roof = 92 + 16 * Math.sin(z / 27.0 + b) * Math.cos(x / 19.0);
            if (y < floor || y > roof) return Terrain.SOLID;
            for (double[] p : pillars.get(z)) if (Math.hypot(x - p[0], z - p[1]) < p[2] + 2 * Math.sin(y / 9.0)) return Terrain.SOLID;
            if (y < 31) return Terrain.LAVA;
            return y > roof - 12 && (x * 31 + z * 17) % 97 == 0 ? Terrain.SOFT : Terrain.AIR;
        });
    }

    /** The same land with something else in one place. All other chunks are shared. */
    Terrain with(int x0, int z0, int x1, int z1, Blocks blocks) {
        Terrain t = new Terrain(x, z, width, length);
        System.arraycopy(pieces, 0, t.pieces, 0, pieces.length);
        for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            int bx = cx * 16, bz = cz * 16;
            t.pieces[(cz - z) * width + cx - x] = piece((a, b, c) -> blocks.at(bx + a, b, bz + c), at(cx, cz).biome());
        }
        return t;
    }

    private static Piece piece(Blocks blocks, int biome) {
        long[] solid = new long[Land.LONGS], light = NONE, lava = NONE;
        for (int i = 0; i < 256; i++) for (int y = 0; y < Land.HEIGHT; y++) {
            int kind = blocks.at(i & 15, y, i >> 4);
            if (kind == AIR) continue;
            if (kind == SOFT && light == NONE) light = new long[Land.LONGS];
            if (kind == LAVA && lava == NONE) lava = new long[Land.LONGS];
            (kind == SOLID ? solid : kind == SOFT ? light : lava)[i * 2 + (y >> 6)] |= 1L << y;
        }
        return new Piece(solid, light, lava, biome);
    }

    /** A strip made by the terrain generator, which isn't in the repo: a head of 4 ints, and per chunk its biome and 8 sections. */
    static Terrain read(Path file) throws IOException {
        try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file), 1 << 16), 1 << 16))) {
            Terrain t = new Terrain(in.readInt(), in.readInt(), in.readInt(), in.readInt());
            byte[][] sections = new byte[8][];
            int[] same = new int[8];
            byte[][] room = new byte[8][1024];
            for (int i = 0; i < t.pieces.length; i++) {
                int biome = in.readByte();
                for (int s = 0; s < 8; s++) {
                    same[s] = in.readByte();
                    sections[s] = same[s] == 4 ? room[s] : null;
                    if (sections[s] != null) in.readFully(sections[s]);
                }
                t.pieces[i] = piece((x, y, z) -> {
                    byte[] b = sections[y >> 4];
                    int at = (y & 15) << 8 | z << 4 | x;
                    return b == null ? same[y >> 4] : b[at >> 2] >> (at & 3) * 2 & 3;
                }, biome);
            }
            return t;
        }
    }
}
