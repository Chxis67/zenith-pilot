package dev.chxis.zenithpilot.ground;

import java.util.List;

/**
 * Hits back at monsters that came for it, with a sword, one after the other. Each hit throws them back further than they get
 * until the next one, so mostly they never reach it. Not where a hit of theirs could push it into lava or over an edge. Magma
 * cubes aren't worth it, because they turn into more of them.
 */
public final class Fight {
    /**
     * From how far it gets ready for them, for how many hard ones each counts when it is about an apple before, and how many there may be
     * of all kinds together. With more it doesn't win often enough, or uses totems, as measured with Ambush in the tests.
     */
    public enum Type {
        /** One hit of a piglin's sword takes 8 health through diamond without a chestplate. */
        ENDERMAN(24, 2, 1), PIGLIN(18, 2, 2), HARD(18, 1, 2), USUAL(10, 0, 5), CREEPER(10, 0, 1),
        /** They stay away and shoot. */
        ARCHER(4, 0, 3),
        /** A piglin with a crossbow stays away and shoots, so it only hits back when that one is beside it. Two are too many. */
        CROSSBOW(16, 1, 1),
        /** One hit takes 14 health with the elytra on. */
        BRUTE(16, 3, 0);

        final double from;
        final int hard;
        final int most;
        Type(double from, int hard, int most) {
            this.from = from;
            this.hard = hard;
            this.most = most;
        }
        /** From how far it turns to them. */
        double fights() { return this == CROSSBOW ? ARCHER.from : from; }
    }

    /** How many it takes on: as many as it wins against, or also some creepers where it can't fly off and the way back takes longer than they do, or any number when leaving didn't help. */
    public enum Dare { USUAL, CREEPERS, ALL }
    private static final int CREEPERS = 3;

    /** @param x,y,z of its feet, @param wide,tall its body */
    public record Foe(int id, Type type, double x, double y, double z, double wide, double tall) { }

    /** The server allows 3 blocks from the eyes to the body. */
    private static final double REACH = 2.9;
    /** Ticks until a hit with a sword has its full force again. Also after taking it in the hand. */
    private static final int CHARGE = 13;
    private static final int LINGER = 15;
    /** Without a chance to hit one for this long it goes on with the work for as long, and then looks again. */
    private static final int PATIENCE = 100;
    /** Ticks. Nothing takes that long, so by then its hits don't count, or it hits something that is only there for us. */
    private static final int LONGEST = 1200;
    /** Blocks. Closer than that there is no time for walking to a better place. */
    private static final double CLOSE = 5;
    /** Health, with what an apple gives on top, to fight with. Below it leaves them. */
    public static final float FIT = 8;
    /** How far a hit pushes it, and how far down it may go from there. */
    private static final double PUSH = 2.5;
    private static final int DOWN = 2, STEPS = 4, THROWN = 5;
    /** A sword also hits what is a block away from the one it is meant for and three from us. With lag they are up to two blocks from where we see them, but where it can't jump it hits all the same. */
    private static final double SWEEP = 3.5, SWEEP_SURELY = 1.5, SWEEP_FROM_US = 5.5;

    /** A creeper it can't hit goes off in 30 ticks. Its explosion does nothing from 6 blocks on. */
    private static final int FUSE = 30, BLOCKED = 4, AWAY = 6;
    private static final double NEXT_TO = 3.2, GONE = 7.5;

    /** Ticks off the ground after which the server surely knows it. */
    private static final int IN_AIR = 2;

    private int charge, linger, waits, fought, flees, blocked, up;

    /** Whether there is someone to fight now, and nothing against it. */
    public boolean wants(Game g, List<Foe> foes) { return wants(g, foes, Dare.USUAL); }
    public boolean wants(Game g, List<Foe> foes, Dare dare) {
        Foe f = near(g, foes);
        if (f == null) {
            waits = fought = 0;
            return linger > 0 && linger-- > 0;
        }
        // A creeper isn't left standing beside it.
        if (f.type == Type.CREEPER && away(g, f) < AWAY) waits = 0;
        if (waits >= PATIENCE) waits = waits < 2 * PATIENCE ? waits + 1 : 0;
        return waits < PATIENCE && fought < LONGEST && able(g, foes, dare);
    }

    /** Whether it could, when they come. */
    public static boolean able(Game g, List<Foe> foes) { return able(g, foes, Dare.USUAL); }
    public static boolean able(Game g, List<Foe> foes, Dare dare) {
        if (!few(g, foes, dare)) return false;
        Cell feet = feet(g);
        double push = push(g, foes);
        if (safe(g, feet, push)) return true;
        // On the way to a better place there is only time while they are far off.
        boolean better = better(g, feet, push) != null;
        for (Foe f : foes) if (away(g, f) < (better ? CLOSE : f.type.from) && !held(g, g.x(), feet.y(), g.z(), g.x() - f.x, g.z() - f.z, push)) return false;
        return true;
    }

    /** @param others that it must not hit, such as players and everything that has done nothing yet */
    public Act tick(Game g, List<Foe> foes, List<Foe> others) {
        charge = g.hold(Stuff.SWORD) ? charge + 1 : 0;
        up = g.onGround() ? 0 : up + 1;
        Foe f = near(g, foes);
        if (f == null) return Act.still(g);
        linger = LINGER;
        waits++;
        fought++;
        Act look = look(g, f);
        // A sword only hits those beside it too when it is swung from the ground. So with one of them there it jumps for it. Only on the way up: the hit gets there a little later, and by then it may have landed.
        boolean jumps = safe(g, feet(g), push(g, foes)), alone = !hitsToo(g, f, others, jumps ? SWEEP : SWEEP_SURELY);
        if (charge >= CHARGE && aims(g, f, g.yaw(), g.pitch()) && (alone || up >= IN_AIR && up <= IN_AIR + 1)) {
            g.hit(f.id);
            charge = waits = blocked = 0;
            return look;
        }
        // Such as when it stands behind the side of the portal. It still goes off there.
        if (f.type == Type.CREEPER && away(g, f) < NEXT_TO && charge >= CHARGE && !aims(g, f, look.yaw(), look.pitch()) && ++blocked > BLOCKED) {
            blocked = 0;
            flees = FUSE;
        }
        if (flees > 0) {
            flees--;
            Act back = g.onGround() ? back(g, foes) : null;
            if (back != null) return back;
        }
        if (!alone && jumps && g.onGround() && charge >= CHARGE - IN_AIR && away(g, f) < REACH) return look.withJump();
        if (away(g, f) < REACH + 1 && charge > CHARGE / 2) return look;
        Cell feet = feet(g);
        double push = push(g, foes);
        if (!g.onGround() || safe(g, feet, push)) return look;
        Cell to = better(g, feet, push), step = to == null ? null : step(g, feet, to);
        return step == null ? look : Walk.to(g, step, feet);
    }

    /** Away from the creepers near it, or null when nothing is further. */
    private static Act back(Game g, List<Foe> foes) {
        var creepers = foes.stream().filter(f -> f.type == Type.CREEPER && away(g, f) < GONE).toList();
        if (creepers.isEmpty()) return null;
        Cell feet = feet(g), best = feet;
        double far = from(creepers, feet);
        for (Cell c : Walk.around(g, List.of(feet), AWAY)) {
            double d = Math.min(GONE, from(creepers, c));
            if (d <= far + 0.5) continue;
            far = d;
            best = c;
        }
        Cell step = best.equals(feet) ? null : step(g, feet, best);
        return step == null ? null : Walk.to(g, step, feet);
    }

    /** Also out of a portal, where nothing else walks from. */
    private static Cell step(Game g, Cell feet, Cell to) {
        if (g.at(feet) != Kind.PORTAL) return Walk.next(g, feet, to);
        Cell best = null;
        for (Side s : Side.FLAT) {
            Cell c = feet.to(s);
            if (Walk.standable(g, c) && Walk.next(g, c, to) != null && (best == null || c.distance(to) < best.distance(to))) best = c;
        }
        return best;
    }

    private static double from(List<Foe> foes, Cell c) { return foes.stream().mapToDouble(f -> Math.hypot(f.x - c.middleX(), f.z - c.middleZ())).min().orElse(GONE); }

    public void reset() { charge = linger = waits = fought = flees = blocked = 0; }

    /** How many of them hit hard, for whether an apple comes before they are there. */
    public static int hard(Game g, List<Foe> foes) { return foes.stream().filter(f -> away(g, f) < f.type.from).mapToInt(f -> f.type.hard).sum(); }

    /** Whether only one or two stand near it that hit from beside it, as it mostly wins against those. */
    public static boolean swords(Game g, List<Foe> foes) {
        var near = foes.stream().filter(f -> away(g, f) < f.type.from).toList();
        return !near.isEmpty() && near.size() <= SWORDS && near.stream().noneMatch(f -> f.type == Type.ARCHER || f.type == Type.CROSSBOW || f.type == Type.BRUTE || f.type == Type.CREEPER);
    }
    private static final int SWORDS = 2;

    /** Those near it, when one of them hits hard and they are more than it wins against. Otherwise none. */
    public static List<Foe> tooHard(Game g, List<Foe> foes) {
        var near = foes.stream().filter(f -> away(g, f) < f.type.from).toList();
        return near.stream().anyMatch(f -> f.type.hard > 0 && near.size() > f.type.most) ? near : List.of();
    }

    /** Whether it is where a hit doesn't push it into anything, or there is no such place. */
    public static boolean settled(Game g, List<Foe> foes) { return safe(g, feet(g), push(g, foes)) || better(g, feet(g), push(g, foes)) == null; }

    /** Whether it has a sword, and they aren't too many for that. */
    public static boolean few(Game g, List<Foe> foes, Dare dare) {
        if (g.has(Stuff.SWORD) == 0) return false;
        if (dare == Dare.ALL) return true;
        int near = 0;
        boolean creepers = dare == Dare.CREEPERS;
        for (Foe f : foes) if (away(g, f) < f.type.from) {
            near++;
            creepers &= f.type == Type.CREEPER;
        }
        if (creepers) return near <= CREEPERS;
        for (Foe f : foes) if (near > f.type.most && away(g, f) < f.type.from) return false;
        return true;
    }

    /** Where it stands, or comes down when a hit has thrown it up. A hoglin throws it so high that every side would look like an edge. */
    private static Cell feet(Game g) {
        Cell c = Walk.feet(g);
        if (!g.onGround()) for (int i = 0; i <= THROWN; i++) if (!g.at(c.up(-i - 1)).free()) return c.up(-i);
        return c;
    }

    /** Two of them can hit it one right after the other. */
    private static double push(Game g, List<Foe> foes) {
        int near = 0;
        for (Foe f : foes) if (away(g, f) < f.type.from) near++;
        return near > 1 ? 2 * PUSH : PUSH;
    }

    private static Foe near(Game g, List<Foe> foes) {
        Foe best = null;
        for (Foe f : foes) if (away(g, f) < f.type.fights() && (best == null || away(g, f) < away(g, best))) best = f;
        return best;
    }

    /** From the eyes to the nearest part of its body. */
    static double away(Game g, Foe f) {
        double r = f.wide / 2, dx = Math.max(0, Math.abs(f.x - g.x()) - r), dz = Math.max(0, Math.abs(f.z - g.z()) - r);
        double dy = Math.max(0, Math.max(f.y - g.eye(), g.eye() - f.y - f.tall));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** At its middle, or at another part of it when something is in front of that, such as a side of the portal. */
    private static Act look(Game g, Foe f) {
        double y = Math.clamp(g.eye(), f.y + 0.2 * f.tall, f.y + 0.6 * f.tall); // not into the eyes of an enderman
        Act middle = at(g, f.x, y, f.z);
        if (away(g, f) >= REACH || aims(g, f, middle.yaw(), middle.pitch())) return middle;
        double r = 0.45 * f.wide;
        for (double h : new double[]{y, f.y + 0.2 * f.tall}) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Act part = at(g, f.x + dx * r, h, f.z + dz * r);
            if (aims(g, f, part.yaw(), part.pitch())) return part;
        }
        return middle;
    }

    private static Act at(Game g, double x, double y, double z) {
        return Act.look((float) Math.toDegrees(Math.atan2(g.x() - x, z - g.z())), (float) Math.toDegrees(-Math.atan2(y - g.eye(), Math.hypot(x - g.x(), z - g.z()))));
    }

    /** Whether the server sees us look at it, with nothing in between and near enough. */
    private static boolean aims(Game g, Foe f, float yaw, float pitch) {
        double p = Math.toRadians(pitch), a = Math.toRadians(yaw), r = f.wide / 2;
        double[] from = {g.x(), g.eye(), g.z()}, d = {-Math.sin(a) * Math.cos(p), -Math.sin(p), Math.cos(a) * Math.cos(p)};
        double[] low = {f.x - r, f.y, f.z - r}, high = {f.x + r, f.y + f.tall, f.z + r};
        double in = 0, out = REACH;
        for (int i = 0; i < 3; i++) {
            if (Math.abs(d[i]) < 1e-9) {
                if (from[i] < low[i] || from[i] > high[i]) return false;
                continue;
            }
            double s = (low[i] - from[i]) / d[i], t = (high[i] - from[i]) / d[i];
            in = Math.max(in, Math.min(s, t));
            out = Math.min(out, Math.max(s, t));
        }
        if (in > out) return false;
        // A portal isn't in the way of a hit.
        Blocks solid = new Blocks() {
            @Override public Kind at(int x, int y, int z) { return g.at(x, y, z) == Kind.PORTAL ? Kind.AIR : g.at(x, y, z); }
            @Override public int top(int x, int z) { return g.top(x, z); }
        };
        var block = Reach.looking(solid, g.x(), g.eye(), g.z(), yaw, pitch);
        return block == null || Reach.distance(block, g.x(), g.eye(), g.z()) > in;
    }

    private static boolean hitsToo(Game g, Foe f, List<Foe> others, double sweep) {
        for (Foe o : others) {
            double r = (f.wide + o.wide) / 2 + sweep;
            if (Math.abs(o.x - f.x) < r && Math.abs(o.z - f.z) < r && o.y < f.y + f.tall + sweep && o.y + o.tall > f.y - sweep && away(g, o) < SWEEP_FROM_US) return true;
        }
        return false;
    }

    /** The nearest place where it can be pushed any way, or null. */
    private static Cell better(Blocks b, Cell feet, double push) {
        for (Cell c : Walk.around(b, List.of(feet), STEPS)) if (safe(b, c, push)) return c;
        return null;
    }

    private static boolean safe(Blocks b, Cell c, double push) {
        for (int i = 0; i < 8; i++) if (!held(b, c.middleX(), c.y(), c.middleZ(), Math.cos(i * Math.PI / 4), Math.sin(i * Math.PI / 4), push)) return false;
        return true;
    }

    /** Whether it stays on good ground when something pushes it that way. */
    private static boolean held(Blocks b, double x, double y, double z, double dx, double dz, double push) {
        double d = Math.max(0.01, Math.hypot(dx, dz));
        for (double s = 0.5; s <= push; s += 0.5) {
            Cell c = Cell.at(x + dx / d * s, y + 0.01, z + dz / d * s);
            if (stops(b.at(c)) || stops(b.at(c.up(1)))) return true;
            Kind k = b.at(c);
            int down = 0;
            while (k.free() && down++ < DOWN + 1) k = b.at(c.up(-down));
            // On ice it slides four times as far.
            if (!k.floor() && k != Kind.PART || k == Kind.ICE || k.floor() && !Walk.holds(b, c.up(-down))) return false;
        }
        return true;
    }

    private static boolean stops(Kind k) { return k.full() || k == Kind.PART; }
}
