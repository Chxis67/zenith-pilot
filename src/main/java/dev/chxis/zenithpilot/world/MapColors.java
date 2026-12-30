package dev.chxis.zenithpilot.world;

/** The colours of the game's own maps. One byte is a colour number times 4 plus a brightness, and 0 to 3 is nothing. */
final class MapColors {
    static final int WATER = 12;
    static final int LOW = 0, NORMAL = 1, HIGH = 2;
    private static final int[] BRIGHTNESS = {180, 220, 255, 135};
    private static final int[] BASE = {0, 8368696, 16247203, 13092807, 16711680, 10526975, 10987431, 31744, 16777215, 10791096, 9923917,
        7368816, 4210943, 9402184, 16776437, 14188339, 11685080, 6724056, 15066419, 8375321, 15892389, 5000268, 10066329, 5013401, 8339378,
        3361970, 6704179, 6717235, 10040115, 1644825, 16445005, 6085589, 4882687, 55610, 8476209, 7340544, 13742497, 10441252, 9787244,
        7367818, 12223780, 6780213, 10505550, 3746083, 8874850, 5725276, 8014168, 4996700, 4993571, 5001770, 9321518, 2430480, 12398641,
        9715553, 6035741, 1474182, 3837580, 5647422, 1356933, 6579300, 14200723, 8365974};
    static final int[] RGB = new int[256];
    /** The nearest map colour for 5 bits of each of red, green and blue. */
    private static final byte[] NEAREST = new byte[1 << 15];

    static {
        for (int i = 4; i < BASE.length * 4; i++) {
            int c = BASE[i >> 2], light = BRIGHTNESS[i & 3];
            RGB[i] = (c >> 16 & 255) * light / 255 << 16 | (c >> 8 & 255) * light / 255 << 8 | (c & 255) * light / 255;
        }
        for (int i = 0; i < NEAREST.length; i++) {
            int r = (i >> 10 & 31) * 255 / 31, g = (i >> 5 & 31) * 255 / 31, b = (i & 31) * 255 / 31, best = Integer.MAX_VALUE;
            for (int j = 4; j < BASE.length * 4; j++) {
                int dr = (RGB[j] >> 16 & 255) - r, dg = (RGB[j] >> 8 & 255) - g, db = (RGB[j] & 255) - b;
                int far = 3 * dr * dr + 4 * dg * dg + 2 * db * db;
                if (far < best) {
                    best = far;
                    NEAREST[i] = (byte) j;
                }
            }
        }
    }

    private MapColors() { }

    static boolean isNothing(byte color) { return (color & 255) < 4; }

    /** The colour of four squares seen from twice as far away. Empty squares don't count. */
    static byte mix(byte a, byte b, byte c, byte d) {
        if (a == b && a == c && a == d) return a;
        int n = 0, red = 0, green = 0, blue = 0;
        for (int i = 0; i < 4; i++) {
            byte at = i == 0 ? a : i == 1 ? b : i == 2 ? c : d;
            if (isNothing(at)) continue;
            int rgb = RGB[at & 255];
            red += rgb >> 16 & 255;
            green += rgb >> 8 & 255;
            blue += rgb & 255;
            n++;
        }
        return n == 0 ? 0 : NEAREST[red / n >> 3 << 10 | green / n >> 3 << 5 | blue / n >> 3];
    }
}
