package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.chunk.Chunk;
import com.zenith.mc.block.Block;
import com.zenith.mc.item.ToolType;
import com.zenith.mc.block.BlockRegistry;
import dev.chxis.zenithpilot.ground.Blocks;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.Kind;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.zenith.Globals.BLOCK_DATA;
import static com.zenith.Globals.BOT;
import static com.zenith.Globals.CACHE;

/** The world as Zenith knows it, in the few kinds that matter on foot. */
final class WorldBlocks implements Blocks {
    private static final int KEEP_MS = 5000, MOST_CHUNKS = 700;
    private static final Set<String> GROUND = Set.of("grass_block", "dirt", "coarse_dirt", "rooted_dirt", "podzol", "mycelium", "moss_block", "stone", "granite", "diorite",
        "andesite", "deepslate", "tuff", "calcite", "dripstone_block", "sandstone", "red_sandstone", "terracotta", "white_terracotta", "orange_terracotta", "yellow_terracotta",
        "brown_terracotta", "red_terracotta", "light_gray_terracotta", "snow_block", "clay", "netherrack", "soul_soil", "crimson_nylium", "warped_nylium", "basalt", "blackstone", "end_stone");
    /** They hurt, trap, slide or blow up, or a click on them does something. */
    private static final Set<String> HARM = Set.of("cactus", "sweet_berry_bush", "magma_block", "powder_snow", "pointed_dripstone", "wither_rose", "cobweb", "campfire", "soul_campfire",
        "frosted_ice", "slime_block", "honey_block", "tnt", "end_portal", "end_gateway", "tripwire", "sculk_shrieker", "sculk_sensor",
        "crafting_table", "note_block", "jukebox", "respawn_anchor", "loom", "cartography_table", "smithing_table", "fletching_table", "beehive", "bee_nest", "observer", "redstone_block",
        "furnace", "blast_furnace", "smoker", "dispenser", "dropper", "barrel", "crafter", "beacon", "command_block", "decorated_pot", "redstone_lamp", "target", "spawner", "trial_spawner");

    /** Not the frosted one, which melts under whoever stands there. */
    private static final Set<String> ICE = Set.of("ice", "packed_ice", "blue_ice");

    /** Whoever is in there climbs and doesn't take off, so it doesn't go in. */
    private static final Set<String> CLIMBS = Set.of("twisting_vines", "twisting_vines_plant", "weeping_vines", "weeping_vines_plant", "vine", "cave_vines", "cave_vines_plant", "ladder", "scaffolding");
    /** What isn't a full block and nobody misses. */
    private static final Set<String> SCRAP = Set.of("snow", "iron_bars", "lantern", "soul_lantern", "chain", "glow_lichen", "bamboo", "big_dripleaf", "azalea",
        "flowering_azalea", "chorus_plant", "candle", "sea_pickle", "turtle_egg");
    private static final List<String> SCRAPS = List.of("_slab", "_stairs", "_carpet", "_fence", "_wall", "_pane", "_candle");
    /** Soul sand and mud are 14/16 high, farmland and paths 15/16. */
    private static final double LOW = 0.87;

    private static Kind[] kinds;

    private record Heights(Chunk chunk, long since, int[] top) { }

    private final Map<Long, Heights> known = new HashMap<>();

    private static Kind[] kinds() {
        if (kinds != null) return kinds;
        Kind[] all = new Kind[BLOCK_DATA.blockStateRegistrySize()];
        for (Block b : BlockRegistry.REGISTRY.getIdMap().values())
            for (int s = b.minStateId(); s <= b.maxStateId() && s < all.length; s++) all[s] = kind(b, s);
        return kinds = all;
    }

    static Kind kind(Block b, int state) {
        String name = b.name();
        if (b.isAir()) return Kind.AIR;
        if (b.destroySpeed() < 0 && !name.equals("nether_portal")) return Kind.PART; // bedrock
        if (name.equals("obsidian")) return Kind.OBSIDIAN;
        if (name.equals("nether_portal")) return Kind.PORTAL;
        if (name.equals("fire") || name.equals("soul_fire")) return Kind.FIRE;
        if (name.contains("lava")) return Kind.LAVA;
        if (ICE.contains(name)) return Kind.ICE;
        if (HARM.contains(name) || name.endsWith("shulker_box") || name.startsWith("infested_")) return Kind.HARM;
        if (BLOCK_DATA.getFluidState(state) != null) return Kind.WATER;
        if (CLIMBS.contains(name)) return Kind.SCRAP;
        var boxes = BLOCK_DATA.getCollisionBoxesFromBlockStateId(state);
        if (boxes.isEmpty() && b.destroySpeed() <= 0.1f) return Kind.PLANT;
        var box = boxes.size() == 1 ? boxes.getFirst() : null;
        if (box == null || !box.isFullBlock()) {
            boolean wide = box != null && box.minX() == 0 && box.minY() == 0 && box.minZ() == 0 && box.maxX() == 1 && box.maxZ() == 1;
            if (wide && box.maxY() > LOW) return Kind.LOW;
            return SCRAP.contains(name) || SCRAPS.stream().anyMatch(name::endsWith) ? Kind.SCRAP : Kind.PART;
        }
        if (name.equals("sand") || name.equals("red_sand")) return Kind.SAND;
        if (b.fallingBlock() || name.startsWith("suspicious_")) return Kind.GRAVEL;
        return GROUND.contains(name) || name.endsWith("_ore") ? Kind.GROUND : Kind.BLOCK;
    }

    /** What it hangs in, or null. */
    static Cell climbs() {
        int x = (int) Math.floor(BOT.getX()), y = (int) Math.floor(BOT.getY()), z = (int) Math.floor(BOT.getZ());
        for (int up = 1; up >= 0; up--) {
            Block b = com.zenith.feature.player.World.getBlock(x, y + up, z);
            if (b != null && CLIMBS.contains(b.name())) return new Cell(x, y + up, z);
        }
        return null;
    }

    /** Of a fortress, a bastion or a base. */
    static boolean built(int x, int y, int z) {
        Block b = com.zenith.feature.player.World.getBlock(x, y, z);
        String name = b == null ? "" : b.name();
        return name.contains("brick") || name.contains("polished") || name.endsWith("_planks") || name.endsWith("concrete");
    }

    /** What takes a second or so with a pickaxe: basalt, blackstone and ore, and soul sand and gravel, where it doesn't help. */
    static boolean slow(int x, int y, int z) {
        Block b = com.zenith.feature.player.World.getBlock(x, y, z);
        return b != null && (b.destroySpeed() > 1 || b.destroySpeed() > 0 && !b.blockTags().contains(ToolType.PICKAXE.getBlockTag()));
    }

    static boolean forest(int x, int y, int z) {
        Block b = com.zenith.feature.player.World.getBlock(x, y, z);
        return b != null && b.name().endsWith("_nylium");
    }

    @Override public Kind at(int x, int y, int z) {
        var chunk = CACHE.getChunkCache().get(x >> 4, z >> 4);
        if (chunk == null) return Kind.UNKNOWN;
        int state = chunk.getBlockStateId(x & 15, y, z & 15);
        Kind[] all = kinds();
        return state >= 0 && state < all.length && all[state] != null ? all[state] : Kind.PART;
    }

    @Override public int top(int x, int z) {
        var chunk = CACHE.getChunkCache().get(x >> 4, z >> 4);
        if (chunk == null) return Integer.MIN_VALUE;
        long key = Chunk.chunkPosToLong(x >> 4, z >> 4), now = System.currentTimeMillis();
        var h = known.get(key);
        if (h == null || h.chunk != chunk || now - h.since > KEEP_MS) {
            if (known.size() > MOST_CHUNKS) known.clear();
            h = new Heights(chunk, now, new int[256]);
            Arrays.fill(h.top, Integer.MIN_VALUE);
            known.put(key, h);
        }
        int i = (x & 15) | (z & 15) << 4;
        if (h.top[i] == Integer.MIN_VALUE) h.top[i] = highest(chunk, x & 15, z & 15);
        return h.top[i];
    }

    /** What was looked up before may be old by now. */
    void forget() { known.clear(); }

    private static int highest(Chunk chunk, int x, int z) {
        for (int y = chunk.maxY(); y >= chunk.minY(); y--) {
            var section = chunk.getChunkSection(y);
            if (section == null || section.isBlockCountEmpty()) y &= ~15;
            else if (kinds()[section.getBlock(x, y & 15, z)] != Kind.AIR) return y + 1;
        }
        return chunk.minY();
    }
}
