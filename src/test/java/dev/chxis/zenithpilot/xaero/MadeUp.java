package dev.chxis.zenithpilot.xaero;

import org.geysermc.mcprotocollib.protocol.data.game.chunk.BitStorage;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.ChunkSection;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.DataPalette;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.PalettedWorldState;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.GlobalPalette;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.MapPalette;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.Palette;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.PaletteType;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.SingletonPalette;
import org.geysermc.mcprotocollib.protocol.data.game.level.LightUpdateData;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Worlds that don't exist, with the real block numbers. */
final class MadeUp {
    static final XaeroBlocks BLOCKS;
    private static final Map<String, Integer> STATES = new HashMap<>();
    static final String[] BIOMES = {"plains", "forest", "ocean", "swamp", "nether_wastes", "crimson_forest", "the_end"};

    static {
        try {
            BLOCKS = XaeroBlocks.ofGame();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        for (int i = 0; i < BLOCKS.states(); i++) STATES.put(BLOCKS.name(i), i);
    }

    interface Blocks { int at(int x, int y, int z); }

    private MadeUp() { }

    static int state(String name) {
        Integer state = STATES.get(name);
        if (state == null) throw new IllegalArgumentException(name);
        return state;
    }

    /** One chunk as it comes from the server. */
    static final class Chunk {
        final int x, z, minSection;
        final int[][] blocks, biomes;
        final byte[][] light;

        Chunk(int x, int z, int minSection, int sections) {
            this.x = x;
            this.z = z;
            this.minSection = minSection;
            blocks = new int[sections][4096];
            biomes = new int[sections][64];
            light = new byte[sections + 1][];
        }

        Chunk fill(Blocks with) {
            for (int s = 0; s < blocks.length; s++) for (int i = 0; i < 4096; i++) blocks[s][i] = with.at(i & 15, s * 16 + (i >> 8), i >> 4 & 15);
            return this;
        }

        void set(int bx, int y, int bz, int state) { blocks[y >> 4][(y & 15) << 8 | bz << 4 | bx] = state; }

        void light(int bx, int y, int bz, int level) {
            byte[] in = light[y >> 4] == null ? light[y >> 4] = new byte[2048] : light[y >> 4];
            int at = (y & 15) << 8 | bz << 4 | bx;
            in[at >> 1] = (byte) (in[at >> 1] & (at % 2 == 0 ? 0xf0 : 0x0f) | level << at % 2 * 4);
        }

        ChunkSection[] sections() {
            ChunkSection[] all = new ChunkSection[blocks.length];
            for (int i = 0; i < all.length; i++) {
                int count = 0;
                for (int state : blocks[i]) if (state != 0) count++;
                all[i] = new ChunkSection(count, data(PaletteType.BLOCK_STATE, blocks[i]), data(PaletteType.BIOME, biomes[i]));
            }
            return all;
        }

        LightUpdateData lights() {
            BitSet sent = new BitSet();
            List<byte[]> updates = new ArrayList<>();
            for (int i = 0; i < light.length; i++) if (light[i] != null) {
                sent.set(i + 1);
                updates.add(light[i]);
            }
            return new LightUpdateData(new long[0], sent.toLongArray(), new long[0], new long[0], List.of(), updates);
        }

        Surface read(boolean nether, long seed) {
            return SurfaceReader.read(sections(), lights(), minSection, x, z, nether, seed, BLOCKS, i -> BIOMES[i]);
        }
    }

    private static DataPalette data(PaletteType type, int[] values) {
        Set<Integer> list = new LinkedHashSet<>();
        for (int v : values) list.add(v);
        PalettedWorldState world = new PalettedWorldState(24, 27_914, 0, 65, 0);
        if (list.size() == 1) return new DataPalette(new SingletonPalette(values[0]), null, type, world);
        int bits = Math.max(type.getMinBitsPerEntry(), 32 - Integer.numberOfLeadingZeros(list.size() - 1));
        Palette palette = bits > 8 ? GlobalPalette.INSTANCE : new MapPalette(bits);
        if (bits > 8) bits = 15;
        else for (int state : list) palette.stateToId(state);
        BitStorage storage = new BitStorage(bits, values.length);
        for (int i = 0; i < values.length; i++) storage.set(i, palette.stateToId(values[i]));
        return new DataPalette(palette, storage, type, world);
    }

    /** Hills, forests, water with ice, plants under it, and the odd lava. */
    static Chunk land(int cx, int cz) {
        int stone = state("stone"), dirt = state("dirt"), grass = state("grass_block[snowy=false]"), sand = state("sand"), water = state("water[level=0]"), ice = state("ice"),
            seagrass = state("seagrass"), kelp = state("kelp_plant"), shortGrass = state("short_grass"), poppy = state("poppy"), lava = state("lava[level=0]"),
            log = state("oak_log[axis=y]"), leaves = state("oak_leaves[distance=1,persistent=false,waterlogged=false]"), snow = state("snow[layers=1]");
        Chunk c = new Chunk(cx, cz, -4, 24);
        Random random = new Random(cx * 341873128712L + cz * 132897987541L);
        int[] heights = new int[256];
        for (int i = 0; i < 256; i++) {
            double x = cx * 16 + (i & 15), z = cz * 16 + (i >> 4);
            heights[i] = 128 + (int) (Math.sin(x / 47) * 9 + Math.cos(z / 39) * 9 + Math.sin((x + z) / 13) * 2);
        }
        c.fill((x, y, z) -> {
            int h = heights[z << 4 | x];
            if (y > h) return y <= 127 ? water : 0;
            if (y == h) return h > 126 ? h > 144 ? stone : grass : sand;
            return y > h - 4 ? dirt : stone;
        });
        for (int i = 0; i < 256; i++) {
            int x = i & 15, z = i >> 4, h = heights[i], dice = random.nextInt(100);
            if (h < 125 && dice < 20) c.set(x, h + 1, z, seagrass);
            else if (h < 122 && dice < 30) for (int y = h + 1; y < 126; y++) c.set(x, y, z, kelp);
            else if (h < 127 && dice > 97) c.set(x, 127, z, ice);
            else if (h > 128 && h < 140 && dice < 25) c.set(x, h + 1, z, dice < 3 ? poppy : shortGrass);
            else if (h > 142) c.set(x, h + 1, z, snow);
        }
        for (int t = random.nextInt(5); t > 0; t--) {
            int x = 2 + random.nextInt(12), z = 2 + random.nextInt(12), h = heights[z << 4 | x];
            if (h < 128 || h > 141) continue;
            for (int y = 1; y < 5; y++) c.set(x, h + y, z, log);
            for (int dx = -2; dx < 3; dx++) for (int dz = -2; dz < 3; dz++) for (int y = 4; y < 7; y++) if (Math.abs(dx) + Math.abs(dz) + y < 9) c.set(x + dx, h + y, z + dz, leaves);
        }
        if (random.nextInt(20) == 0) {
            int h = heights[8 << 4 | 8];
            c.set(8, h, 8, lava);
            for (int d = 0; d < 8; d++) c.light(8 + d, h + 1, 8, 15 - d);
        }
        for (int[] section : c.biomes) for (int i = 0; i < 64; i++) {
            double x = cx * 4 + (i & 3), z = cz * 4 + (i >> 2 & 3);
            section[i] = Math.sin(x / 40) + Math.cos(z / 31) > 0.6 ? 1 : Math.sin(x / 47 * 4) * 9 + Math.cos(z / 39 * 4) * 9 < -4 ? 2 : 0;
        }
        return c;
    }

    /** Any block anywhere, with much air, water and glass in between, to find where this reads other than Xaero. */
    static Chunk mess(int cx, int cz, boolean nether, long seed) {
        Random random = new Random(seed);
        String[] often = {"water[level=0]", "water[level=3]", "glass", "ice", "white_stained_glass", "red_stained_glass_pane[east=false,north=false,south=false,waterlogged=true,west=false]",
            "tall_seagrass[half=upper]", "torch", "bubble_column[drag=true]", "lava[level=0]", "stone", "bedrock", "oak_planks", "frosted_ice[age=1]", "frosted_ice[age=2]", "tinted_glass", "slime_block"};
        Chunk c = new Chunk(cx, cz, nether ? 0 : -4, 8);
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            int state = 0;
            for (int y = 126; y >= 0; y--) {
                // Long stretches of the same, so that deep water and high air happen.
                if (random.nextInt(4) == 0) {
                    int dice = random.nextInt(10);
                    state = dice < 4 ? 0 : dice < 9 ? state(often[random.nextInt(often.length)]) : random.nextInt(BLOCKS.states());
                }
                c.set(x, y, z, state);
            }
        }
        for (int s = 0; s < 8; s++) {
            c.light[s] = new byte[2048];
            random.nextBytes(c.light[s]);
            for (int i = 0; i < 64; i++) c.biomes[s][i] = random.nextInt(BIOMES.length);
        }
        return c;
    }
}
