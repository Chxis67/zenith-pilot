package dev.chxis.zenithpilot.core;

import java.util.Arrays;

/**
 * A piece of a trail that it followed without a break, from where it got on it to where it left it.
 *
 * @param number its name, never used twice. Newer ones have higher numbers
 * @param end    null while it follows it
 * @param from   as milliseconds, or 0 when that isn't known
 * @param to     when it was last on it, or 0
 * @param blocks of trail from where it was found until the end of this piece, or 0 when that isn't known
 * @param rough  blocks that the line may lie beside what it flew
 * @param points x, z, x, z and so on, in the direction it flew. Only one place when it was sent there and no trail was there
 */
public record Followed(int number, String dimension, Begin begin, End end, long from, long to, double blocks, int rough, int[] points) {
    public enum Begin {
        FOUND,
        /** A way at a split that it hadn't taken before. */
        SPLIT,
        /** A trail that it had left here. */
        WENT_ON,
        /** The same trail as the piece before this one, behind a gap. */
        AGAIN,
        /** From a file that doesn't say it. */
        UNKNOWN
    }

    public enum End {
        ENDED,
        /** It had something else to do. */
        LEFT,
        /** It goes on with the next piece, behind a gap. */
        GAP
    }

    /** Whether there was no trail where it was sent. */
    public boolean isNothing() { return points.length == 2 && end == End.ENDED && begin != Begin.AGAIN; }

    /** Blocks from a place to the line. */
    public double far(double x, double z) {
        double best = Math.hypot(points[0] - x, points[1] - z);
        for (int i = 0; i + 3 < points.length; i += 2) best = Math.min(best, beside(x, z, points[i], points[i + 1], points[i + 2], points[i + 3]));
        return best;
    }

    /** The same line with fewer points. None that is left out lies further beside it than this. */
    public static int[] thin(int[] points, double blocks) {
        int n = points.length / 2;
        if (n < 3) return points;
        boolean[] keep = new boolean[n];
        keep[0] = keep[n - 1] = true;
        int[] open = new int[2 * n];
        int size = 0;
        open[size++] = 0;
        open[size++] = n - 1;
        while (size > 0) {
            int b = open[--size], a = open[--size], worst = -1;
            double most = blocks;
            for (int i = a + 1; i < b; i++) {
                double far = beside(points[2 * i], points[2 * i + 1], points[2 * a], points[2 * a + 1], points[2 * b], points[2 * b + 1]);
                if (far > most) {
                    most = far;
                    worst = i;
                }
            }
            if (worst < 0) continue;
            keep[worst] = true;
            open[size++] = a;
            open[size++] = worst;
            open[size++] = worst;
            open[size++] = b;
        }
        int[] left = new int[points.length];
        int at = 0;
        for (int i = 0; i < n; i++) if (keep[i]) {
            left[at++] = points[2 * i];
            left[at++] = points[2 * i + 1];
        }
        return Arrays.copyOf(left, at);
    }

    /** Blocks from a place to a line from a to b. */
    public static double beside(double x, double z, double ax, double az, double bx, double bz) {
        double dx = bx - ax, dz = bz - az, all = dx * dx + dz * dz, t = all == 0 ? 0 : Math.clamp(((x - ax) * dx + (z - az) * dz) / all, 0, 1);
        return Math.hypot(ax + t * dx - x, az + t * dz - z);
    }
}
