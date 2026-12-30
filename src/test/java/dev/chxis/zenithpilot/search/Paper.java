package dev.chxis.zenithpilot.search;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** A made-up map to draw flights and trails on, in chunks. */
final class Paper implements Squares {
    private final Map<Place, byte[]> squares = new HashMap<>();
    private final Map<Place, Integer> versions = new HashMap<>();
    final AtomicInteger read = new AtomicInteger();

    @Override public Map<Place, String> stamps(String dimension) {
        Map<Place, String> all = new HashMap<>();
        if (dimension.equals("overworld")) versions.forEach((place, version) -> all.put(place, version.toString()));
        return all;
    }

    @Override public byte[] square(String dimension, Place place) {
        read.incrementAndGet();
        return squares.get(place);
    }

    private byte at(int x, int z) {
        byte[] square = squares.get(new Place(x >> 8, z >> 8));
        return square == null ? UNSEEN : square[(z & 255) * 256 + (x & 255)];
    }

    void set(int x, int z, byte what) {
        Place place = new Place(x >> 8, z >> 8);
        squares.computeIfAbsent(place, p -> new byte[256 * 256])[(z & 255) * 256 + (x & 255)] = what;
        versions.merge(place, 1, Integer::sum);
    }

    private interface Dot { void at(int x, int z); }

    private static void line(double half, Dot dot, double... points) {
        for (int i = 3; i < points.length; i += 2) {
            double x = points[i - 3], z = points[i - 2], dx = points[i - 1] - x, dz = points[i] - z, length = Math.hypot(dx, dz);
            for (int cz = (int) (Math.min(z, z + dz) - half); cz <= Math.max(z, z + dz) + half; cz++) {
                for (int cx = (int) (Math.min(x, x + dx) - half); cx <= Math.max(x, x + dx) + half; cx++) {
                    double t = Math.clamp(((cx - x) * dx + (cz - z) * dz) / (length * length), 0, 1);
                    if (Math.hypot(cx - x - t * dx, cz - z - t * dz) <= half) dot.at(cx, cz);
                }
            }
        }
    }

    /** We flew here, and saw this many chunks to each side. */
    Paper flight(double half, double... points) {
        line(half, (x, z) -> { if (at(x, z) == UNSEEN) set(x, z, NEW); }, points);
        return this;
    }

    /** Someone else flew here. It only shows where we have seen the land, so the flights have to be drawn first. */
    Paper trail(double half, double... points) {
        line(half, (x, z) -> { if (at(x, z) != UNSEEN) set(x, z, OLD); }, points);
        return this;
    }
}
