package dev.chxis.zenithpilot.ground;

/** The place of one block. */
public record Cell(int x, int y, int z) {
    public static Cell at(double x, double y, double z) { return new Cell((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)); }

    public Cell add(int dx, int dy, int dz) { return new Cell(x + dx, y + dy, z + dz); }
    Cell to(Side s) { return add(s.x, s.y, s.z); }
    Cell up(int n) { return add(0, n, 0); }
    public double distance(Cell o) { return Math.sqrt((double) (x - o.x) * (x - o.x) + (y - o.y) * (y - o.y) + (z - o.z) * (z - o.z)); }
    public double middleX() { return x + 0.5; }
    public double middleZ() { return z + 0.5; }
}
