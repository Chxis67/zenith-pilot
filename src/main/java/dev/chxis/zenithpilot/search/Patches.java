package dev.chxis.zenithpilot.search;

import java.util.Arrays;
import java.util.List;

/** Finds places that are old much wider than a trail, where someone stayed or went back and forth, and that go on into unseen land. */
final class Patches {
    /** Chunks. A trail that only crosses another one doesn't get this wide. */
    static final int LEAST_WIDTH = 15;
    /** Someone who stands still makes 21 by 21 chunks old, which says little. */
    private static final int LEAST_AREA = 700, LEAST_LENGTH = 30;
    /** Longer than this many times its width it's a wide trail. */
    private static final double LONGEST = 3;
    /** No wider than one flight shows. */
    private static final int NARROW = 30, OUTSIDE = 40;
    /** Of its outer edge, how much has to touch unseen land. */
    private static final double LEAST_OPEN = 0.15;

    private final Land land;
    private final Width width;
    private final boolean[] used = new boolean[Land.SIDE * Land.SIDE];
    private final int[] queue = new int[Land.SIDE * Land.SIDE];

    Patches(Land land, Width width) {
        this.land = land;
        this.width = width;
    }

    /** Those in the middle square. */
    void find(List<Spot> into) {
        Arrays.fill(used, false);
        for (int z = Land.SQUARE; z < 2 * Land.SQUARE; z++) for (int x = Land.SQUARE; x < 2 * Land.SQUARE; x++) {
            int at = z * Land.SIDE + x;
            if (used[at] || width.at(at) < LEAST_WIDTH) continue;
            Spot spot = look(at);
            if (spot != null) into.add(spot);
        }
    }

    private Spot look(int first) {
        int size = 1, widest = 0;
        used[first] = true;
        queue[0] = first;
        for (int i = 0; i < size; i++) {
            widest = Math.max(widest, width.at(queue[i]));
            size = around(i, size, LEAST_WIDTH);
        }
        // Only the middle parts are wide. What lies around them belongs to it too.
        for (int from = 0, step = 0; step < widest / 2; step++) for (int to = size; from < to; from++) size = around(from, size, 1);

        double x = 0, z = 0, openX = 0, openZ = 0;
        int open = 0, edge = 0, ancient = 0;
        for (int i = 0; i < size; i++) {
            int at = queue[i], cx = at % Land.SIDE, cz = at / Land.SIDE;
            x += cx;
            z += cz;
            if (width.at(at) == 1) edge++;
            if (land.cells[at] == Land.ANCIENT) ancient++;
            if (!land.open(at)) continue;
            open++;
            openX += cx;
            openZ += cz;
        }
        x /= size;
        z /= size;
        if (size < LEAST_AREA || open < edge * LEAST_OPEN || !Land.inMiddle(x, z)) return null;
        double xx = 0, zz = 0, xz = 0;
        for (int i = 0; i < size; i++) {
            double dx = queue[i] % Land.SIDE - x, dz = queue[i] / Land.SIDE - z;
            xx += dx * dx;
            zz += dz * dz;
            xz += dx * dz;
        }
        // The sides of a box that is spread out as much.
        double mean = (xx + zz) / 2 / size, apart = Math.hypot((xx - zz) / 2, xz) / size;
        double length = Math.sqrt(12 * (mean + apart)), across = Math.sqrt(12 * Math.max(0.1, mean - apart));
        if (length < LEAST_LENGTH || length > across * LONGEST) return null;
        if (across <= NARROW && isBand(size)) return null;
        double dx = openX / open - x, dz = openZ / open - z, far = Math.hypot(dx, dz);
        boolean oneSide = far > across * 0.2;
        return new Spot(land.left + (int) Math.round(x), land.top + (int) Math.round(z), oneSide ? dx / far : 0, oneSide ? dz / far : 0,
            (int) Math.round(across), 0, (int) Math.round(length), 1, 0, size, 1, ancient * 2 > size);
    }

    /** Whether as much old land lies just outside, so this is only a part of a wide trail or a highway. */
    private boolean isBand(int size) {
        int all = size;
        for (int from = 0, step = 0; step < OUTSIDE; step++) for (int to = all; from < to; from++) all = around(from, all, 1);
        for (int i = size; i < all; i++) used[queue[i]] = false;
        return all - size > size * 0.8;
    }

    private int around(int i, int size, int least) {
        if (!Land.inside(queue[i])) return size;
        for (int n = 0; n < 9; n++) {
            int next = queue[i] + (n / 3 - 1) * Land.SIDE + n % 3 - 1;
            if (used[next] || width.at(next) < least) continue;
            used[next] = true;
            queue[size++] = next;
        }
        return size;
    }
}
