package dev.chxis.zenithpilot.xaero;

import java.util.Arrays;

/** What Xaero's map would save about one chunk. Columns are x &lt;&lt; 4 | z, like in its files. */
public final class Surface {
    final char[] state = new char[256];
    final short[] height = new short[256];
    /** Height of the highest thing shown, such as the top of the water. */
    final short[] top = new short[256];
    /** From blocks, just above the ground. */
    final byte[] light = new byte[256];
    final byte[] biome = new byte[256];
    /** The names that biome points into. */
    String[] biomes = new String[1];
    /** How many layers lie over each column, from the top down, and then all of them: state | opacity &lt;&lt; 16 | light &lt;&lt; 20. */
    final byte[] overs = new byte[256];
    int[] over = new int[0];

    static int over(int state, int opacity, int light) { return state | opacity << 16 | light << 20; }

    long hash() {
        long h = 1125899906842597L;
        for (int i = 0; i < 256; i++) {
            h = h * 1000003 + (state[i] | (long) height[i] << 16 | (long) top[i] << 32 ^ (long) light[i] << 52);
            h = h * 1000003 + (biomes[biome[i]].hashCode() * 31L + overs[i]);
        }
        return h * 1000003 + Arrays.hashCode(over);
    }
}
