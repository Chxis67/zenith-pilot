package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.trip.Coast;

/** Land and sea on a piece of the map, by chunk, as it was at one moment. */
final class Chart implements Coast {
    /** The server looks this far for a place for the other portal. */
    private static final int REACH = 16;
    /** A shore is nearly as good as land: the server finds the dry corner. */
    private static final double SHORE = 0.12;
    /** Points in a chunk. */
    private static final int POINTS = TopDown.SIDE * TopDown.SIDE;

    private final int west, north, side;
    /** Dry points and wet points of each chunk. */
    private final byte[] dry, wet;

    /** @param west,north the first chunk */
    Chart(int west, int north, int side) {
        this.west = west;
        this.north = north;
        this.side = side;
        dry = new byte[side * side];
        wet = new byte[side * side];
    }

    /** @param tile on level 1 */
    void take(Tile tile) {
        for (int i = 0; i < tile.colors.length; i++) {
            if (MapColors.isNothing(tile.colors[i])) continue;
            int x = tile.key.x() * 32 + i % Tile.SIDE / TopDown.SIDE - west, z = tile.key.z() * 32 + i / Tile.SIDE / TopDown.SIDE - north;
            if (x < 0 || z < 0 || x >= side || z >= side) continue;
            ((tile.colors[i] & 255) >> 2 == MapColors.WATER ? wet : dry)[z * side + x]++;
        }
    }

    @Override public Is at(double x, double z) {
        int land = 0, sea = 0, chunks = 0;
        for (int cx = chunk(x - REACH); cx <= chunk(x + REACH); cx++) for (int cz = chunk(z - REACH); cz <= chunk(z + REACH); cz++) {
            chunks++;
            if (cx < west || cz < north || cx >= west + side || cz >= north + side) continue;
            int at = (cz - north) * side + cx - west;
            land += dry[at];
            sea += wet[at];
        }
        double all = chunks * POINTS;
        if (land >= all * SHORE) return Is.LAND;
        return land + sea > all * 0.8 ? Is.SEA : Is.UNKNOWN;
    }

    private static int chunk(double at) { return (int) Math.floor(at) >> 4; }
}
