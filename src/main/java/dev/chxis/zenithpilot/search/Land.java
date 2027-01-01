package dev.chxis.zenithpilot.search;

import java.util.Arrays;

/** Three by three squares of the map, one byte for each chunk. What lies in the middle one can be judged with all that is around it. */
final class Land {
    static final int SQUARE = Squares.SIDE, SIDE = SQUARE * 3;
    static final byte UNSEEN = Squares.UNSEEN, NEW = Squares.NEW, OLD = Squares.OLD, ANCIENT = Squares.OLD_1_12;

    final byte[] cells = new byte[SIDE * SIDE];
    /** The chunk at the first cell. */
    int left, top;

    /** Which square is in the middle now. The nine come by {@link #put}. */
    void around(int squareX, int squareZ) {
        left = (squareX - 1) * SQUARE;
        top = (squareZ - 1) * SQUARE;
    }

    /** @param square one of the nine, or null when nothing was seen there */
    void put(int column, int row, byte[] square) {
        for (int z = 0; z < SQUARE; z++) {
            int to = (row * SQUARE + z) * SIDE + column * SQUARE;
            if (square == null) Arrays.fill(cells, to, to + SQUARE, UNSEEN);
            else System.arraycopy(square, z * SQUARE, cells, to, SQUARE);
        }
    }

    byte at(int x, int z) { return x < 0 || z < 0 || x >= SIDE || z >= SIDE ? UNSEEN : cells[z * SIDE + x]; }
    boolean old(int x, int z) { return at(x, z) >= OLD; }

    /** Not on the outermost line, so all eight neighbours are there. */
    static boolean inside(int at) {
        int x = at % SIDE, z = at / SIDE;
        return x > 0 && z > 0 && x < SIDE - 1 && z < SIDE - 1;
    }

    static boolean inMiddle(double x, double z) { return x >= SQUARE && z >= SQUARE && x < 2 * SQUARE && z < 2 * SQUARE; }

    /** An old chunk that lies against something we never got. */
    boolean open(int at) {
        return cells[at] >= OLD && inside(at) && (cells[at - 1] == UNSEEN || cells[at + 1] == UNSEEN || cells[at - SIDE] == UNSEEN || cells[at + SIDE] == UNSEEN);
    }
}
