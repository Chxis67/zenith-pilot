package dev.chxis.zenithpilot.ground;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The portal it came out of and one step in front of that, closed at eye height, so that nothing that walks sees it and can hit it.
 * In there it looks round in peace, eats, steps out for going back, and builds itself up out of reach. The step stays open above.
 */
public final class Nook {
    /** Free blocks it takes to stand up there and take off. */
    private static final int HEAD = 4, HIGHEST = 7;
    /** Steps through the open that get walls before it opens the cell, so far that it still reaches them. */
    private static final int OPEN = 3;

    private final Cell front;
    private final List<Cell> walls;
    private final int up;
    /** A way out of there that is closed too. */
    private final List<Cell> way;

    private Nook(Cell front, List<Cell> walls, int up, List<Cell> way) {
        this.way = way;
        this.front = front;
        this.walls = walls;
        this.up = up;
    }

    /** Where it can step out to. */
    public Cell front() { return front; }
    /** Only the portal, because they stand where the step belongs. It has to stand outside for a moment before a portal takes it, so it can't stay like that. */
    public boolean shell(Blocks b) { return b.at(front) == Kind.PORTAL; }
    public List<Cell> walls() { return walls; }

    /** @param feet where it stands in the portal, @param from where they come from, @return null when there is no place for that */
    public static Nook of(Blocks b, Cell feet, List<Cell> from) {
        if (b.at(feet) != Kind.PORTAL) return null;
        // On the top of the frame, or that is a wall right beside it when a rocket pushes. That is four blocks, and out of reach.
        int top = 1;
        while (top < HIGHEST && b.at(feet.up(top)) == Kind.PORTAL) top++;
        top++;
        Cell front = null;
        List<Cell> rock = List.of();
        int most = -1;
        boolean kept = false;
        for (Side s : Side.FLAT) {
            Cell c = feet.to(s);
            if (taken(c, from)) {
                kept |= b.at(c) == Kind.AIR;
                continue;
            }
            if (b.at(c) != Kind.AIR || b.at(c.up(1)) != Kind.AIR || !b.at(c.up(-1)).firm() || !Hollow.safe(b, c) || !Hollow.safe(b, c.up(1))) continue;
            // With rock close by it takes the steps to that in as well: they stand all round it later, and then a tunnel can't begin.
            List<Cell> to = rock(b, c, s);
            if (to.stream().anyMatch(t -> taken(t, from))) to = List.of();
            int high = free(b, c, top + HEAD) + (to.isEmpty() ? 0 : 100 - to.size());
            if (high > most) {
                most = high;
                front = c;
                rock = to;
            }
        }
        if (front == null && !kept) return null;
        List<Cell> portal = portal(b, feet);
        List<Cell> shell = walls(b, portal, from);
        if (front == null) return new Nook(feet, shell, top, List.of());
        List<Cell> inside = new ArrayList<>(portal);
        inside.add(front);
        for (Cell c : rock) if (!inside.contains(c)) inside.add(c);
        List<Cell> walls = walls(b, inside, from);
        // No block goes where one of them stands. Then only the portal itself for now, when that is better.
        if (walls.stream().filter(c -> taken(c.up(-1), from)).count() > shell.stream().filter(c -> taken(c.up(-1), from)).count()) return new Nook(feet, shell, top, List.of());
        return new Nook(front, walls, top, rock);
    }

    /** Its walls on the side of someone who stands there. */
    public List<Cell> toward(double x, double z) {
        return walls.stream().filter(c -> (c.middleX() - front.middleX()) * (x - front.middleX()) + (c.middleZ() - front.middleZ()) * (z - front.middleZ()) > 0).toList();
    }

    /** The same with these walls before the others. */
    public Nook first(List<Cell> these) {
        List<Cell> all = new ArrayList<>(these);
        for (Cell c : walls) if (!these.contains(c)) all.add(c);
        return new Nook(front, List.copyOf(all), up, way);
    }

    /** Whether a step goes through one of its walls. */
    public boolean through(Cell from, Cell to) { return Hollow.cells(from, to).stream().anyMatch(walls::contains); }

    /** The one place where it stands in a tunnel, closed in on all sides. */
    public static Nook here(Blocks b, Cell feet, List<Cell> from) {
        List<Cell> walls = new ArrayList<>(walls(b, List.of(feet), from));
        // Where the tunnel comes down to there, they look in over that.
        if (b.at(feet.up(2)).free()) for (Side s : Side.FLAT) if (b.at(feet.to(s)).floor() && !b.at(feet.up(2).to(s)).full()) walls.add(feet.up(2).to(s));
        return new Nook(feet, List.copyOf(walls), 0, List.of());
    }

    /** Only the portal itself, which takes the fewest blocks. For when they are there already. */
    public static Nook alone(Blocks b, Cell feet, List<Cell> from) { return new Nook(feet, walls(b, portal(b, feet), from), 0, List.of()); }

    /** @param way to the step in front of it */
    public record In(Cell portal, Hollow.Way way) { }
    private static final int STEPS = 8;

    /** The shortest way on foot into a portal close by, around its frame but not past them, or null. One of them in there would go along. */
    public static In in(Blocks b, Cell feet, List<Cell> from, int far) {
        if (from.stream().anyMatch(c -> b.at(c) == Kind.PORTAL)) return null;
        In best = null;
        for (int dx = -far; dx <= far; dx++) for (int dz = -far; dz <= far; dz++) for (int dy = -1; dy <= 1; dy++) {
            Cell c = feet.add(dx, dy, dz);
            if (b.at(c) != Kind.PORTAL || b.at(c.up(-1)) == Kind.PORTAL) continue;
            for (Side s : Side.FLAT) {
                if (b.at(c.to(s)) != Kind.AIR) continue;
                var way = Hollow.back(b, feet, c.to(s));
                if (way != null && way.way().size() <= STEPS && (best == null || way.way().size() < best.way.way().size()) && way.way().stream().noneMatch(from::contains)) best = new In(c, way);
            }
        }
        return best;
    }

    private static List<Cell> portal(Blocks b, Cell feet) {
        List<Cell> portal = new ArrayList<>(List.of(feet));
        for (int i = 0; i < portal.size() && i < 24; i++) for (Side s : Side.FLAT) {
            Cell c = portal.get(i).to(s);
            if (b.at(c) == Kind.PORTAL && !portal.contains(c)) portal.add(c);
        }
        return portal;
    }

    /** The blocks that something so wide stands in the way of, its own one first. */
    public static List<Cell> stands(double x, double y, double z) {
        List<Cell> all = new ArrayList<>(List.of(Cell.at(x, y + 0.5, z)));
        for (int i = 0; i < 4; i++) {
            Cell c = Cell.at(x + (i < 2 ? -HALF : HALF), y + 0.5, z + (i % 2 == 0 ? -HALF : HALF));
            if (!all.contains(c)) all.add(c);
        }
        return all;
    }
    private static final double HALF = 0.31;

    /** Whether one of them stands where a wall is still missing. */
    public boolean blocked(Blocks b, List<Cell> from) { return walls.stream().anyMatch(c -> !b.at(c).full() && taken(c.up(-1), from)); }

    /** Whether one of them stands there, or higher or lower by one. */
    private static boolean taken(Cell c, List<Cell> from) { return from.stream().anyMatch(f -> f.x() == c.x() && f.z() == c.z() && Math.abs(f.y() - c.y()) < 2); }

    private static List<Cell> walls(Blocks b, List<Cell> inside, List<Cell> from) {
        List<Cell> walls = new ArrayList<>();
        for (Cell in : inside) for (Side s : Side.FLAT) {
            Cell c = in.to(s);
            if (inside.contains(c)) continue;
            if (!b.at(c.up(1)).full() && !walls.contains(c.up(1))) walls.add(c.up(1));
            // Who stands lower looks in below that.
            if (!b.at(c).full() && !b.at(c.up(-1)).floor() && !walls.contains(c)) walls.add(c);
        }
        walls.sort(Comparator.comparingDouble(c -> from.stream().mapToDouble(f -> Math.hypot(f.x() - c.x(), f.z() - c.z())).min().orElse(0)));
        // No block goes there yet, and the others help already.
        walls.sort(Comparator.comparing(c -> taken(c.up(-1), from)));
        return List.copyOf(walls);
    }

    /** Whether something beside that step looks in there. */
    public static boolean open(Blocks b, Cell from, Cell to) {
        for (Cell in : Hollow.cells(from, to)) if (in.y() > Math.min(from.y(), to.y())) for (Side s : Side.FLAT) {
            Cell c = in.to(s);
            if ((c.x() != from.x() || c.z() != from.z()) && (c.x() != to.x() || c.z() != to.z()) && b.at(c) != Kind.PORTAL && !b.at(c).full()) return true;
        }
        return false;
    }

    /** From there straight on to the first rock, or nothing when that is too far. */
    private static List<Cell> rock(Blocks b, Cell c, Side s) {
        List<Cell> all = new ArrayList<>();
        for (int i = 0; i <= OPEN; i++, c = c.to(s)) {
            if (Hollow.digs(b, c) && Hollow.digs(b, c.up(1))) return all;
            if (i == OPEN || b.at(c) != Kind.AIR || b.at(c.up(1)) != Kind.AIR || !b.at(c.up(-1)).firm() || !Hollow.safe(b, c) || !Hollow.safe(b, c.up(1))) return List.of();
            all.add(c);
        }
        return List.of();
    }

    public boolean closed(Blocks b) { return walls.stream().allMatch(c -> b.at(c).full()); }

    /** The same with walls along the first steps of a tunnel, up to where that is in the rock, or null when it isn't soon enough. */
    public Nook along(Blocks b, List<Cell> tunnel) {
        if (!tunnel.getFirst().equals(front)) return null;
        List<Cell> opens = new ArrayList<>(), all = new ArrayList<>(walls);
        for (int i = 1; i < tunnel.size(); i++) opens.addAll(Hollow.cells(tunnel.get(i - 1), tunnel.get(i)));
        for (int i = 0; i < tunnel.size(); i++) {
            Cell in = tunnel.get(i);
            // They look in at the height of their own eyes, and lower only when it goes down there.
            int lowest = Math.min(in.y(), Math.min(tunnel.get(Math.max(0, i - 1)).y(), tunnel.get(Math.min(tunnel.size() - 1, i + 1)).y()));
            var column = new java.util.LinkedHashSet<>(List.of(in, in.up(1)));
            for (Cell c : opens) if (c.x() == in.x() && c.z() == in.z() && Math.abs(c.y() - in.y()) < 4) column.add(c);
            boolean open = false;
            for (Cell from : column) for (Side s : Side.FLAT) {
                Cell c = from.to(s);
                if (c.y() == front.y() && lowest >= front.y() || opens.contains(c) || i > 0 && c.x() == front.x() && c.z() == front.z() || b.at(c) == Kind.PORTAL || b.at(c).full()) continue;
                open = true;
                if (!all.contains(c)) all.add(c);
            }
            // From there on it is closed by itself.
            if (!open && i > 0 && !way.contains(in)) break;
            if (open && (i > OPEN || Math.abs(in.y() - front.y()) > 1)) return null;
        }
        all.removeAll(opens);
        return new Nook(front, List.copyOf(all), up, List.copyOf(tunnel));
    }

    /** Whether that is in there, or in the way out of it. */
    public boolean in(Blocks b, Cell c) { return b.at(c) == Kind.PORTAL || c.x() == front.x() && c.z() == front.z() && c.y() >= front.y() || way.stream().anyMatch(w -> w.x() == c.x() && w.z() == c.z() && c.y() >= w.y() && c.y() < w.y() + 3); }

    private static int free(Blocks b, Cell c, int most) {
        int high = 0;
        while (high < most && b.at(c.up(high)) == Kind.AIR && Hollow.safe(b, c.up(high))) high++;
        return high;
    }

    /** Blocks it can go up there, or 0 when the roof is too low for that to help. */
    public int up(Blocks b) { return free(b, front, up + HEAD) == up + HEAD ? up : 0; }

    /** Down again through its own blocks, when it can't take off up there. The walls are still around that. */
    public Builder down(int pace) {
        return new Builder((g, feet) -> {
            Cell below = feet.up(-1);
            var spot = feet.x() == front.x() && feet.z() == front.z() && feet.y() > front.y() ? Reach.any(g, feet.middleX(), PortalPlan.eyes(g, feet), feet.middleZ(), below) : null;
            return new PortalPlan.Job(spot == null ? PortalPlan.What.DONE : PortalPlan.What.DIG, spot == null ? null : below, spot == null ? null : Stuff.PICKAXE, spot, null);
        }, pace);
    }

    /** Whether it stands up there. */
    public boolean on(Cell feet) { return feet.x() == front.x() && feet.z() == front.z() && feet.y() > front.y(); }

    /** Up on the spot. It is over as well when that doesn't go on: then it takes off from where it is. */
    public Builder pillar(int up, int pace) {
        return new Builder((g, feet) -> {
            boolean on = feet.x() == front.x() && feet.z() == front.z() && feet.y() < front.y() + up && g.at(feet.up(2)) == Kind.AIR && g.has(Stuff.FILLER) > 0;
            return new PortalPlan.Job(on ? PortalPlan.What.STEP : PortalPlan.What.DONE, on ? feet : null, on ? Stuff.FILLER : null, null, null);
        }, pace);
    }
}
