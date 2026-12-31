package dev.chxis.zenithpilot.fly;

import com.zenith.mc.block.BlockRegistry;
import dev.chxis.zenithpilot.ground.Kind;

import java.util.Arrays;

/** What the plugin takes every state of the game's blocks for, for tests on land from a real server. */
public final class Kinds {
    private static final Kind[] ALL = new Kind[40000];
    static {
        Arrays.fill(ALL, Kind.UNKNOWN);
        for (var b : BlockRegistry.REGISTRY.getIdMap().values()) for (int s = b.minStateId(); s <= b.maxStateId(); s++) ALL[s] = WorldBlocks.kind(b, s);
    }

    private Kinds() { }

    public static Kind of(int state) { return state < 0 || state >= ALL.length ? Kind.UNKNOWN : ALL[state]; }
}
