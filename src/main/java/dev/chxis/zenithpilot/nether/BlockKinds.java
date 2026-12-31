package dev.chxis.zenithpilot.nether;

import com.zenith.mc.block.Block;
import com.zenith.mc.block.BlockRegistry;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.ChunkSection;

import java.util.BitSet;
import java.util.Set;

/** Which block states are in the way and which are lava, to tell {@link Land} about chunks as ZenithProxy has them. */
public final class BlockKinds {
    private static final Set<String> AIR = Set.of("air", "cave_air", "void_air");
    private static final int SECTIONS = Land.HEIGHT / 16;

    /** Lava washes these away. A block that isn't known to be light stops it. */
    private static final Set<String> LIGHT = Set.of("fire", "soul_fire", "weeping_vines", "weeping_vines_plant", "twisting_vines", "twisting_vines_plant",
        "crimson_roots", "warped_roots", "nether_sprouts", "crimson_fungus", "warped_fungus", "brown_mushroom", "red_mushroom", "nether_wart",
        "torch", "wall_torch", "soul_torch", "soul_wall_torch", "redstone_wire", "redstone_torch", "redstone_wall_torch", "rail", "powered_rail",
        "detector_rail", "activator_rail", "cobweb", "vine", "glow_lichen", "tripwire", "lever");

    private final BitSet air = new BitSet(), lava = new BitSet(), light = new BitSet(), still = new BitSet();

    /** From ZenithProxy's own block data. */
    public static BlockKinds ofGame() {
        var all = new BlockKinds();
        for (Block b : BlockRegistry.REGISTRY.getIdMap().values()) all.set(b.name(), b.minStateId(), b.maxStateId());
        return all;
    }

    void set(String name, int first, int last) {
        if (AIR.contains(name)) air.set(first, last + 1);
        if (LIGHT.contains(name)) light.set(first, last + 1);
        if (!name.equals("lava")) return;
        lava.set(first, last + 1);
        // The first of its 16 states is a source, the others are lava that runs.
        still.set(first);
    }

    /** Unknown ones are in the way. */
    public boolean blocked(int state) { return !air.get(state); }
    public boolean lava(int state) { return lava.get(state); }

    /** A chunk came. The sections go from the bottom of the world up. */
    public void came(Land land, int cx, int cz, ChunkSection[] sections) {
        long[] blocked = new long[Land.LONGS], hot = new long[Land.LONGS], source = new long[Land.LONGS], washed = new long[Land.LONGS];
        for (int s = 0; s < SECTIONS && s < sections.length; s++) {
            var section = sections[s];
            if (section == null || section.isBlockCountEmpty()) continue;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                int state = section.getBlock(x, y, z);
                if (air.get(state)) continue;
                int i = (z * 16 + x) * 2 + (s >> 2);
                long bit = 1L << s * 16 + y;
                blocked[i] |= bit;
                if (lava.get(state)) hot[i] |= bit;
                if (still.get(state)) source[i] |= bit;
                if (light.get(state)) washed[i] |= bit;
            }
        }
        land.came(cx, cz, new Land.Blocks(blocked, hot, source, washed));
    }

    /** One block is another one now. */
    public void changed(Land land, int x, int y, int z, int state) { land.changed(x, y, z, blocked(state), lava(state), still.get(state), light.get(state)); }
}
