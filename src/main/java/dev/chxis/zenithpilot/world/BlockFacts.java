package dev.chxis.zenithpilot.world;

import com.zenith.mc.block.Block;
import com.zenith.mc.block.BlockRegistry;

import java.util.Set;

import static com.zenith.Globals.BLOCK_DATA;

/** What the map needs to know about each block state, looked up by its number. */
public final class BlockFacts {
    static final byte FLUID = 1, FLOWING = 2, STONE = 4, DEEP = 8, NETHERRACK = 16, NEW_NETHER = 32, PORTAL = 64;
    private static final Set<String> STONES = Set.of("stone", "granite", "diorite", "andesite", "dirt", "gravel");
    /** In every nether chunk made since 1.16, and in none before. */
    private static final Set<String> NETHER_1_16 = Set.of("nether_gold_ore", "ancient_debris", "blackstone", "basalt", "soul_soil",
        "crimson_nylium", "warped_nylium", "crimson_stem", "warped_stem", "nether_wart_block", "warped_wart_block", "shroomlight");

    /** Xaero's World Map leaves these out, and so do we, or the parts of the map that come from there would look different. */
    private static final Set<String> NOT_DRAWN = Set.of("short_grass", "tall_grass", "large_fern");

    private final byte[] colors, facts;

    BlockFacts(int states) {
        colors = new byte[states];
        facts = new byte[states];
    }

    /** From ZenithProxy's own block data. */
    public static BlockFacts ofGame() {
        var blocks = BlockRegistry.REGISTRY.getIdMap().values();
        int most = 0;
        for (Block b : blocks) most = Math.max(most, b.maxStateId());
        BlockFacts all = new BlockFacts(most + 1);
        for (Block b : blocks) {
            for (int state = b.minStateId(); state <= b.maxStateId(); state++) {
                var fluid = BLOCK_DATA.getFluidState(state);
                all.set(state, b.name(), b.mapColorId(), fluid != null, fluid != null && !fluid.source());
            }
        }
        return all;
    }

    void set(int state, String name, int color, boolean fluid, boolean flowing) {
        colors[state] = (byte) (NOT_DRAWN.contains(name) ? 0 : color);
        int fact = 0;
        if (fluid) fact |= FLUID;
        if (flowing) fact |= FLOWING;
        if (STONES.contains(name)) fact |= STONE;
        if (name.equals("deepslate") || name.equals("tuff") || name.startsWith("deepslate_") && name.endsWith("_ore")) fact |= DEEP;
        if (name.equals("netherrack")) fact |= NETHERRACK;
        if (NETHER_1_16.contains(name)) fact |= NEW_NETHER;
        if (name.equals("nether_portal")) fact |= PORTAL;
        facts[state] = (byte) fact;
    }

    int color(int state) { return state >= 0 && state < colors.length ? colors[state] : 0; }
    boolean is(int state, byte fact) { return state >= 0 && state < facts.length && (facts[state] & fact) != 0; }
}
