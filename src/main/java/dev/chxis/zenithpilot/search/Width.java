package dev.chxis.zenithpilot.search;

/** How wide the old land is around each chunk, up to the nearest that isn't old. Land we haven't seen ends it too. */
final class Width {
    private final int[] far = new int[Land.SIDE * Land.SIDE];

    /** Three for a step and four for one across, which comes close to the real distance. */
    void measure(Land land) {
        int side = Land.SIDE;
        for (int i = 0; i < far.length; i++) far[i] = land.cells[i] >= Land.OLD ? 3 * side : 0;
        for (int z = 1; z < side - 1; z++) for (int x = 1; x < side - 1; x++) {
            int i = z * side + x;
            if (far[i] > 0) far[i] = Math.min(Math.min(far[i], far[i - 1] + 3), Math.min(Math.min(far[i - side] + 3, far[i - side - 1] + 4), far[i - side + 1] + 4));
        }
        for (int z = side - 2; z > 0; z--) for (int x = side - 2; x > 0; x--) {
            int i = z * side + x;
            if (far[i] > 0) far[i] = Math.min(Math.min(far[i], far[i + 1] + 3), Math.min(Math.min(far[i + side] + 3, far[i + side + 1] + 4), far[i + side - 1] + 4));
        }
    }

    /** In chunks, or 0 for what isn't old. */
    int at(int cell) { return Math.max(0, (2 * far[cell] + 1) / 3 - 1); }
}
