package dev.chxis.zenithpilot.ground;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Where a portal goes. Columns 0 to 3 go along X or Z, row 0 stands on the ground, and the corners are left out:
 * <pre>
 * row 4   h  O  O  .
 * row 3   O  .  .  O
 * row 2   O  .  .  O
 * row 1   O  .  h* O
 * row 0   h  O  O  h
 * col     0  1  2  3
 * </pre>
 * O is obsidian, h holds something else up, and h* is only a step and goes again. The account stands in column 2.
 */
public record Frame(Cell start, boolean alongX) {
    static final int HIGH = 5, WIDE = 4;
    /** Obsidian for one. */
    public static final int PIECES = 10;
    /** How far from where it stands a portal may be. */
    public static final int REACH = 4;
    private static final int FAR = 16;
    /** Nothing that burns this close. */
    private static final int SPARE = 4;
    static final int[][] OBSIDIAN = {{2, 0}, {1, 0}, {0, 1}, {3, 1}, {0, 2}, {3, 2}, {0, 3}, {3, 3}, {1, 4}, {2, 4}};
    static final int[][] INSIDE = {{1, 1}, {2, 1}, {1, 2}, {2, 2}, {1, 3}, {2, 3}};

    public Cell cell(int column, int row) { return start.add(alongX ? column : 0, row, alongX ? 0 : column); }
    Cell cell(int[] at) { return cell(at[0], at[1]); }
    int column(Cell c) { return alongX ? c.x() - start.x() : c.z() - start.z(); }
    int row(Cell c) { return c.y() - start.y(); }
    /** Blocks in front of the frame or, below 0, behind it. */
    int off(Cell c) { return alongX ? c.z() - start.z() : c.x() - start.x(); }
    Cell before(int column, int row, int off) { return cell(column, row).add(alongX ? 0 : off, 0, alongX ? off : 0); }

    boolean complete(Blocks b) {
        for (int[] o : OBSIDIAN) if (b.at(cell(o)) != Kind.OBSIDIAN) return false;
        return true;
    }

    public boolean lit(Blocks b) {
        for (int[] i : INSIDE) if (b.at(cell(i)) != Kind.PORTAL) return false;
        return true;
    }

    /** Something pushed it so far away that it is better to begin a new one there. */
    public boolean left(Blocks b, Cell feet) { return cell(2, 0).distance(feet) > (done(b) == 0 && !lit(b) ? REACH + 2 : FAR); }

    /** Whether it has gone out, and what is beside it runs in. Nobody lights it then, and nobody should stand in it. */
    public boolean floods(Blocks b) {
        if (lit(b)) return false;
        for (int[] i : INSIDE) for (int off = -1; off <= 1; off++) {
            Kind k = b.at(before(i[0], i[1], off));
            if (k == Kind.LAVA || k == Kind.WATER) return true;
        }
        return false;
    }

    /** How many of the ten are there. */
    public int done(Blocks b) {
        int n = 0;
        for (int[] o : OBSIDIAN) if (b.at(cell(o)) == Kind.OBSIDIAN) n++;
        return n;
    }

    /** Why it can't stand here, or null: level, firm ground below, room for it, and for standing in front of it on one side. */
    String wrong(Blocks b) {
        for (int c = 0; c < WIDE; c++) {
            if (!b.at(cell(c, -1)).firm()) return "no firm ground";
            for (int r = 0; r <= HIGH; r++) {
                Kind k = b.at(cell(c, r));
                boolean corner = r == 0 && (c == 0 || c == WIDE - 1); // nothing but support goes there
                if (k != Kind.AIR && !(k == Kind.PLANT && r < 2) && !(corner && k.firm())) return "something in the way";
            }
        }
        if (!open(b, -1) && !open(b, 1)) return "no room in front of it";
        for (int c = -SPARE; c < WIDE + SPARE; c++) for (int off = -SPARE; off <= SPARE; off++) for (int r = -2; r <= HIGH + SPARE; r++) {
            Kind k = b.at(before(c, r, off));
            if (k == Kind.LAVA || k == Kind.FIRE || k == Kind.HARM || k == Kind.ICE) return "lava or something else that hurts is close";
            if (k == Kind.WATER && r >= 0 && Math.abs(off) < 2 && c >= -1 && c <= WIDE) return "water would run into it";
        }
        return null;
    }

    private boolean open(Blocks b, int off) {
        for (int c = 0; c < WIDE; c++) {
            if (!b.at(before(c, -1, off)).firm()) return false;
            for (int r = 0; r < 3; r++) if (!b.at(before(c, r, off)).free()) return false;
        }
        return true;
    }

    /** The one that burns next to or around someone, also one that the server made, or null. */
    public static Frame burning(Blocks b, Cell feet, int reach) {
        Frame best = null;
        for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) for (int dy = -2; dy <= 2; dy++) for (int along = 0; along < 2; along++) {
            Cell c = feet.add(dx, dy, dz);
            if (b.at(c) != Kind.PORTAL) continue;
            Frame f = new Frame(c.add(along == 0 ? -1 : 0, -1, along == 0 ? 0 : -1), along == 0);
            if (f.lit(b) && (best == null || f.cell(2, 1).distance(feet) < best.cell(2, 1).distance(feet))) best = f;
        }
        return best;
    }

    /** One that went out next to someone, with nothing in it, or null. A ghast is enough for that. */
    public static Frame out(Blocks b, Cell feet, int reach) {
        Frame best = null;
        for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) for (int dy = -2; dy <= 2; dy++) for (int along = 0; along < 2; along++) {
            Cell c = feet.add(dx, dy, dz);
            if (b.at(c) != Kind.OBSIDIAN) continue;
            Frame f = new Frame(c.add(along == 0 ? -1 : 0, 0, along == 0 ? 0 : -1), along == 0);
            if (!f.complete(b)) continue;
            boolean empty = true;
            for (int[] i : INSIDE) empty &= b.at(f.cell(i)) == Kind.AIR;
            if (empty && (best == null || f.cell(2, 1).distance(feet) < best.cell(2, 1).distance(feet))) best = f;
        }
        return best;
    }

    /** For the log. */
    public static String whyNot(Blocks b, Cell feet) {
        var all = new java.util.TreeMap<String, Integer>();
        for (int dx = -REACH; dx <= REACH; dx++) for (int dz = -REACH; dz <= REACH; dz++) {
            Frame f = new Frame(feet.add(dx - 2, 0, dz), true);
            String why = f.wrong(b);
            all.merge(why != null ? why : Walk.next(b, feet, f.cell(2, 0)) == null ? "no way there" : "good", 1, Integer::sum);
        }
        return all.toString();
    }

    private double front(Cell feet) {
        double d = Double.POSITIVE_INFINITY;
        for (int off = -1; off <= 1; off += 2) for (int column = 1; column <= 2; column++) d = Math.min(d, before(column, 0, off).distance(feet));
        return d;
    }

    /** One that burns, or that only has to be lit again, that it can walk to, or null. */
    public static Frame there(Blocks b, Cell feet, int reach) {
        Frame f = burning(b, feet, reach);
        if (f == null) f = out(b, feet, reach);
        if (f == null) return null;
        for (int column = 1; column <= 2; column++) for (int side = -1; side <= 1; side += 2) for (int up = 1; up >= 0; up--)
            if (Walk.next(b, feet, f.before(column, up, side)) != null) return f;
        return null;
    }

    /** The nearest place around someone standing there, or null. */
    public static Frame near(Blocks b, Cell feet, int reach) {
        List<Frame> all = new ArrayList<>();
        for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) for (int dy = -1; dy <= 1; dy++)
            for (int along = 0; along < 2; along++) {
                Cell stand = feet.add(dx, dy, dz);
                all.add(new Frame(stand.add(along == 0 ? -2 : 0, 0, along == 0 ? 0 : -2), along == 0));
            }
        // Best right behind the portal to be, because it is built from there.
        all.sort(Comparator.comparingDouble(f -> f.front(feet)));
        for (Frame f : all) if (f.wrong(b) == null && Walk.next(b, feet, f.cell(2, 0)) != null) return f;
        return null;
    }
}
