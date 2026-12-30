package dev.chxis.zenithpilot.search;

/** How much a place is worth, up to about 100, and why in plain words. */
final class Score {
    /** From here on it is good and not only a maybe. */
    static final int GOOD = 65;
    /** Blocks in the overworld. Everyone has been closer to the middle than this. */
    private static final double CROWDED = 50_000;
    /** Chunks beside the middle of a highway. */
    private static final int HIGHWAY = 16;
    private static final int LONG = 96;
    /** More old land than this around a trail, and it can only be a maybe. */
    private static final double BUSY = 0.5;

    private Score() { }

    static int of(Spot s, boolean both, boolean row, double scale) {
        double away = Math.hypot(s.x(), s.z()) * 16 * scale, points = Math.min(1, away / 1_000_000) * 10;
        if (away < CROWDED) points -= 35 * (1 - away / CROWDED);
        if (s.isPatch()) {
            points += 40 + 40 * Math.min(1, (s.area() - 700) / 4000.0);
            if (onHighway(s)) points -= 35;
            return (int) Math.round(points);
        }
        points += 35 + 35 * Math.min(1, Math.max(0, s.straight() - 16) / 110.0);
        // Both ways are open then, and the better one is chosen.
        points += 10 * outward(s);
        if (followed(s)) points += 10;
        if (zigzags(s)) points -= 12;
        // So a long one is only a maybe, and a short one is still told.
        if (row) points -= s.straight() >= 60 ? 25 : 15;
        points -= 35 * Math.clamp((s.busy() - 0.42) / 0.2, 0, 1);
        if (s.gap() > 0) points -= 20;
        if (onHighway(s) && along(s)) points -= 45;
        if (s.busy() > BUSY) points = Math.min(points, GOOD - 1);
        return (int) Math.round(points);
    }

    static boolean zigzags(Spot s) { return s.length() >= LONG && s.direct() < 0.6 && s.straight() < LONG; }

    /** We flew along it for a long time and it kept its way, so whoever made it was going somewhere. */
    private static boolean followed(Spot s) { return s.length() >= LONG && s.straight() >= LONG && s.direct() > 0.8; }

    /** 1 straight away from 0, 0 and -1 straight towards it. */
    static double outward(Spot s) {
        double away = Math.hypot(s.x(), s.z());
        return away < 1 ? 0 : (s.x() * s.dx() + s.z() * s.dz()) / away;
    }

    /** The straight and the diagonal ones from 0, 0. */
    static boolean onHighway(Spot s) {
        int x = Math.abs(s.x()), z = Math.abs(s.z());
        return Math.min(x, z) <= HIGHWAY || Math.abs(x - z) <= HIGHWAY * 1.4;
    }

    private static boolean along(Spot s) {
        double x = Math.abs(s.dx()), z = Math.abs(s.dz());
        return Math.abs(s.x()) <= HIGHWAY ? z > 0.97 : Math.abs(s.z()) <= HIGHWAY ? x > 0.97 : Math.abs(x - z) < 0.3 && s.x() * (double) s.z() * s.dx() * s.dz() > 0;
    }

    static String why(Spot s, boolean both, boolean row, double scale) {
        StringBuilder why = new StringBuilder();
        String way = way(s.dx(), s.dz());
        if (s.isPatch()) {
            why.append("About ").append(blocks(s.width())).append(" by ").append(blocks(s.length())).append(" blocks of ").append(s.ancient() ? "1.12" : "old").append(" chunks, ")
                .append(way.isEmpty() ? "with unseen land around it." : "and more may lie to the " + way + ".");
        } else {
            boolean zigzag = zigzags(s);
            why.append(s.ancient() ? "A 1.12 trail" : "A trail").append(zigzag ? " that zigzags" : s.straight() < 24 && s.length() > 32 ? " that turns just before here" : " that runs straight for " + (s.straight() >= TrailEnds.FAR - 8 ? "over " : "") + blocks(zigzag ? s.length() : s.straight()) + " blocks")
                .append(both ? " and crosses our flight. It goes on " : ". It goes out ").append(way).append(both ? ", and the other way too." : " into unseen land.");
            if (row) why.append(" There are more beside it, so it may only be someone's search.");
            if (s.gap() > 0) why.append(" It must turn or end within ").append(blocks(s.gap())).append(" blocks.");
            if (s.busy() > BUSY) why.append(" Much is old around it, so it's hard to tell apart.");
            if (outward(s) < -0.7) why.append(" It leads towards 0, 0.");
        }
        if (onHighway(s) && (s.isPatch() || along(s))) why.append(" It may just be the highway.");
        else if (Math.hypot(s.x(), s.z()) * 16 * scale < CROWDED) why.append(" Many have been this close to 0, 0.");
        return why.toString();
    }

    /** Rounded, since it is only roughly known. */
    private static int blocks(int chunks) { return Math.max(100, (int) Math.round(chunks * 16 / 100.0) * 100); }

    /** North is where z gets smaller. */
    static String way(double dx, double dz) {
        if (dx == 0 && dz == 0) return "";
        String[] ways = {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};
        return ways[Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(-dx, dz)) / 45), 8)];
    }
}
