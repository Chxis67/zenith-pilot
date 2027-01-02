package dev.chxis.zenithpilot.web;

import dev.chxis.zenithpilot.core.Followed;
import dev.chxis.zenithpilot.core.Followed.Begin;
import dev.chxis.zenithpilot.core.Followed.End;
import dev.chxis.zenithpilot.core.Tasks;
import dev.chxis.zenithpilot.world.Portals;
import dev.chxis.zenithpilot.world.SavedWorldMap;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** All trails in one part of the map: the lines it followed, and marks for what is done and what is still open. */
final class TrailLayer {
    static final int MOST_POINTS = 12_000, MOST_MARKS = 1000;
    /** Steps between two marks, which are about as wide as that. */
    private static final int APART = 14;
    /** Blocks from a trail to a portal that it passes close to. A trail is about 130 wide, and the line is somewhere on it. */
    private static final double NEAR = 160;
    /** Blocks. The portals are looked up in squares of this size. */
    private static final int SQUARE = 256;

    record Box(double west, double north, double east, double south) {
        private boolean has(double x, double z) { return x >= west && x <= east && z >= north && z <= south; }
        private boolean touches(int x1, int z1, int x2, int z2) { return Math.max(x1, x2) >= west && Math.min(x1, x2) <= east && Math.max(z1, z2) >= north && Math.min(z1, z2) <= south; }
        private Box wider(double by) { return new Box(west - by, north - by, east + by, south + by); }
    }

    /** What a mark says, the most important first. Where there isn't room for all, those stay. */
    private enum Kind { SPLIT, LEFT, END, NOTHING, TAKEN, WENT_ON, FOUND, PORTAL }

    private final String dimension;
    private final Box box;
    private final double step;

    /** @param step blocks for each pixel */
    TrailLayer(String dimension, Box box, double step) {
        this.dimension = dimension;
        this.box = box;
        this.step = step;
    }

    private boolean isHere(String where) { return dimension.equals(SavedWorldMap.dimension(where)); }

    /** Each as x, z, x, z and so on, in the direction it flew. Only what touches the box, and rougher when that is still too much. */
    void lines(ArrayNode out, List<Followed> all) {
        for (double rough = step; ; rough = Math.max(1, rough * 2)) {
            List<int[]> parts = new ArrayList<>();
            int points = 0;
            for (Followed f : all) if (isHere(f.dimension()) && !f.isNothing()) for (int[] part : inBox(Followed.thin(f.points(), rough))) {
                parts.add(part);
                points += part.length / 2;
            }
            // Two points for each line is the least there can be.
            if (points > MOST_POINTS && points > 2 * parts.size()) continue;
            for (int[] part : parts.subList(Math.max(0, parts.size() - MOST_POINTS / 2), parts.size())) {
                ArrayNode one = out.addArray();
                for (int v : part) one.add(v);
            }
            return;
        }
    }

    private List<int[]> inBox(int[] p) {
        List<int[]> parts = new ArrayList<>();
        int from = -1;
        for (int i = 0; i + 3 < p.length + 2; i += 2) {
            boolean in = i + 3 < p.length && box.touches(p[i], p[i + 1], p[i + 2], p[i + 3]);
            if (in && from < 0) from = i;
            if (in || from < 0) continue;
            parts.add(Arrays.copyOfRange(p, from, i + 2));
            from = -1;
        }
        return parts;
    }

    /** From far away only the most important one in each square. The squares don't move with the box, so the same ones stay. */
    void marks(ArrayNode out, List<Followed> all, List<Tasks.Split> open, Portals portals) {
        Map<Kind, List<ObjectNode>> marks = new HashMap<>();
        // They come closest first, which changes all the time.
        for (Tasks.Split s : open.stream().sorted(Comparator.comparingInt(Tasks.Split::number)).toList()) if (isHere(s.dimension()) && box.has(s.x(), s.z())) {
            ObjectNode one = mark(marks, s.left() ? Kind.LEFT : Kind.SPLIT, s.x(), s.z(), s.seen()).put("number", s.number()).put("own", s.own()).put("going", s.going());
            WebSite.put(one, "yaw", s.yaw());
            WebSite.put(one, "blocks", s.blocks());
            WebSite.put(one, "seconds", s.seconds());
        }
        for (Followed f : all) if (isHere(f.dimension())) {
            int[] p = f.points();
            int n = p.length;
            Kind begin = switch (f.begin()) {
                case FOUND -> Kind.FOUND;
                case SPLIT -> Kind.TAKEN;
                case WENT_ON -> Kind.WENT_ON;
                case AGAIN, UNKNOWN -> null;
            };
            if (f.isNothing()) {
                if (box.has(p[0], p[1])) mark(marks, Kind.NOTHING, p[0], p[1], f.to()).put("begin", f.begin().name());
                continue;
            }
            if (begin != null && n > 2 && box.has(p[0], p[1])) WebSite.put(mark(marks, begin, p[0], p[1], f.from()), "yaw", Math.toDegrees(Math.atan2(p[0] - p[2], p[3] - p[1])));
            if (f.end() == End.ENDED && box.has(p[n - 2], p[n - 1])) mark(marks, Kind.END, p[n - 2], p[n - 1], f.to()).put("followed", Math.round(f.blocks()));
        }
        if (portals != null) portals(marks, all, portals);
        List<ObjectNode> left = new ArrayList<>();
        for (Kind kind : Kind.values()) left.addAll(marks.getOrDefault(kind, List.of()));
        for (double apart = step * APART; ; apart = Math.max(1, apart * 2)) {
            left = thin(left, apart);
            if (left.size() > MOST_MARKS) continue;
            left.forEach(out::add);
            return;
        }
    }

    private static ObjectNode mark(Map<Kind, List<ObjectNode>> marks, Kind kind, double x, double z, long time) {
        ObjectNode one = WebSettings.JSON.createObjectNode().put("kind", kind.name()).put("x", Math.round(x)).put("z", Math.round(z)).put("time", time);
        marks.computeIfAbsent(kind, k -> new ArrayList<>()).add(one);
        return one;
    }

    private static List<ObjectNode> thin(List<ObjectNode> marks, double apart) {
        if (apart < 1) return marks;
        Set<List<Long>> full = new HashSet<>();
        return marks.stream().filter(m -> full.add(List.of((long) Math.floor(m.path("x").asLong() / apart), (long) Math.floor(m.path("z").asLong() / apart)))).toList();
    }

    /** Only those on a trail or right beside it. The rest has a layer of its own. */
    private void portals(Map<Kind, List<ObjectNode>> marks, List<Followed> all, Portals portals) {
        Box wide = box.wider(NEAR);
        Map<Long, List<Portals.Portal>> squares = new HashMap<>();
        for (Portals.Portal p : portals.in(dimension, box.west, box.north, box.east, box.south, 0, Integer.MAX_VALUE)) squares.computeIfAbsent(square(x(p), z(p)), k -> new ArrayList<>()).add(p);
        if (squares.isEmpty()) return;
        Map<Portals.Portal, Boolean> found = new HashMap<>();
        for (Followed f : all) if (isHere(f.dimension()) && !f.isNothing()) {
            int[] p = f.points();
            int n = p.length;
            for (int i = 0; i + 3 < n; i += 2) if (wide.touches(p[i], p[i + 1], p[i + 2], p[i + 3])) {
                double ax = p[i], az = p[i + 1], bx = p[i + 2], bz = p[i + 3];
                int steps = (int) Math.ceil(Math.hypot(bx - ax, bz - az) / SQUARE);
                for (int k = 0; k <= steps; k++) {
                    double t = steps == 0 ? 0 : (double) k / steps, x = ax + (bx - ax) * t, z = az + (bz - az) * t;
                    if (!wide.has(x, z)) continue;
                    for (int sx = -SQUARE; sx <= SQUARE; sx += SQUARE) for (int sz = -SQUARE; sz <= SQUARE; sz += SQUARE) for (Portals.Portal one : squares.getOrDefault(square(x + sx, z + sz), List.of())) {
                        if (Followed.beside(x(one), z(one), ax, az, bx, bz) > NEAR) continue;
                        boolean leads = f.end() == End.ENDED && Math.hypot(x(one) - p[n - 2], z(one) - p[n - 1]) <= NEAR || f.begin() == Begin.FOUND && Math.hypot(x(one) - p[0], z(one) - p[1]) <= NEAR;
                        found.merge(one, leads, Boolean::logicalOr);
                    }
                }
            }
        }
        found.forEach((p, leads) -> mark(marks, Kind.PORTAL, x(p), z(p), p.seen() * 1000).put("leads", leads));
    }

    private static int x(Portals.Portal p) { return p.x() * 16 + 8; }
    private static int z(Portals.Portal p) { return p.z() * 16 + 8; }
    private static long square(double x, double z) { return Math.floorDiv((long) Math.floor(x), SQUARE) * 0x1_0000_0000L + Math.floorDiv((long) Math.floor(z), SQUARE); }
}
