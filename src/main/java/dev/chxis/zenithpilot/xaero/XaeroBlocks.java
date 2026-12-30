package dev.chxis.zenithpilot.xaero;

import com.zenith.mc.block.Block;
import com.zenith.mc.block.BlockRegistry;
import com.zenith.mc.block.BlockStatePropertyDefinition;
import com.zenith.mc.block.BlockStatePropertyRegistry;
import com.zenith.mc.block.properties.api.Property;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.zenith.Globals.BLOCK_DATA;

/**
 * What Xaero's World Map makes of each block state, looked up by its number. The list in xaero-blocks.txt comes from the
 * real mod: Map Link's test class XaeroBlocks writes it.
 */
public final class XaeroBlocks {
    /** Ground is what ends up on the map. Blocks over it, such as water, are kept as a layer on top. */
    static final int GROUND = 0, AIR = 1, UNSEEN = 2, OVER = 3, KIND = 3;
    static final int WATER = 4, LAVA = 8;
    /** Not taken for the nether's roof, and looked through on the way to the bottom of water. */
    static final int SOFT = 16, CLEAR = 32;

    private final byte[] facts, dims;
    private final short[] pictures;
    private final Block[] blocks;
    /** The state of plain water. */
    final int water;

    private XaeroBlocks(Collection<Block> all) throws IOException {
        int most = 0;
        for (Block b : all) most = Math.max(most, b.maxStateId());
        facts = new byte[most + 1];
        dims = new byte[most + 1];
        pictures = new short[most + 1];
        blocks = new Block[most + 1];
        Map<String, Block> byName = new HashMap<>();
        for (Block b : all) {
            byName.put(b.name(), b);
            for (int state = b.minStateId(); state <= b.maxStateId(); state++) {
                blocks[state] = b;
                var fluid = BLOCK_DATA.getFluidState(state);
                if (fluid != null) facts[state] |= (byte) (fluid.lava() ? LAVA : WATER);
            }
        }
        water = byName.get("water").minStateId();
        Map<String, Integer> known = new HashMap<>();
        for (String[] line : lines()) {
            boolean wet = line[1].endsWith("[waterlogged=true]");
            Block b = byName.get(wet ? line[1].substring(0, line[1].indexOf('[')) : line[1]);
            if (b == null) continue; // newer than this version
            for (int state = b.minStateId(); state <= b.maxStateId(); state++) {
                if (wet && (facts[state] & WATER) == 0) continue;
                switch (line[0]) {
                    case "air" -> facts[state] |= AIR;
                    case "unseen" -> facts[state] |= UNSEEN;
                    case "soft" -> facts[state] |= SOFT;
                    case "clear" -> facts[state] |= CLEAR;
                    case "over" -> {
                        facts[state] |= OVER;
                        dims[state] = Byte.parseByte(line[2]);
                        // Each age of frosted ice has its own picture.
                        String picture = b.name().equals("frosted_ice") ? "frosted_ice_" + (state - b.minStateId()) : line[3];
                        pictures[state] = known.computeIfAbsent(picture, k -> known.size()).shortValue();
                    }
                    default -> throw new IOException("xaero-blocks.txt has a line it shouldn't");
                }
            }
        }
    }

    public static XaeroBlocks ofGame() throws IOException {
        return new XaeroBlocks(BlockRegistry.REGISTRY.getIdMap().values());
    }

    private static List<String[]> lines() throws IOException {
        var in = XaeroBlocks.class.getResourceAsStream("/xaero-blocks.txt");
        if (in == null) throw new IOException("The plugin has no xaero-blocks.txt");
        List<String[]> lines = new ArrayList<>();
        try (var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) lines.add(line.split(" "));
        }
        return lines;
    }

    int states() { return facts.length; }
    int facts(int state) { return state >= 0 && state < facts.length ? facts[state] : AIR; }
    /** How much light it takes away. */
    int dims(int state) { return dims[state]; }
    /** Blocks with the same picture lying on each other are one layer. */
    int picture(int state) { return pictures[state]; }

    /** Such as "oak_stairs[facing=east,half=top]". Numbers differ between versions of the game, names hardly ever. */
    String name(int state) {
        Block block = blocks[state];
        if (block == null) return "air";
        BlockStatePropertyDefinition properties = BlockStatePropertyRegistry.STATES.get(block.id());
        if (properties == null || properties.getPropertiesByName().isEmpty()) return block.name();
        int left = state - block.minStateId();
        // The last property changes first.
        String text = "";
        for (Property<?> p : properties.getPropertiesByName().values().asList().reverse()) {
            int size = p.getPossibleValues().size();
            text = p.getName() + "=" + value(p, left % size) + (text.isEmpty() ? "" : "," + text);
            left /= size;
        }
        return block.name() + "[" + text + "]";
    }

    private static <T extends Comparable<T>> String value(Property<T> property, int index) {
        return property.getName(property.getPossibleValues().get(index));
    }
}
