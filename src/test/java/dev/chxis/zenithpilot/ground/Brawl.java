package dev.chxis.zenithpilot.ground;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Builds a portal in the nether while something attacks, to see whether that kills the account. Builder, Foot, Care, Danger, Totems
 * and the way out of a fire are the real ones. Damage, ranges and pauses of the mobs are those of the game on hard, their ways
 * are simpler. Like Ambush, but here it has a sword, hits throw both sides back, and there is a platform to fall from. A slow server isn't in here: it slows the mobs down too.
 */
final class Brawl {
    enum Who {
        GHAST(21, 60, 10, 0, 4, 4), BLAZE(21, 47, 20, 0, 0.6, 1.8), ENDERMAN(10, 30, 40, 0, 0.6, 2.9), WITHER_SKELETON(10, 30, 20, 0, 0.7, 2.4), ZOMBIE(10, 30, 20, 2, 0.6, 1.95), HOGLIN(10, 30, 40, 0, 1.4, 1.4),
        SKELETON(10, 30, 20, 0, 0.6, 1.99), MAGMA_CUBE(10, 30, 16, 12, 2.08, 2.08), MAGMA_MIDDLE(10, 30, 4, 6, 1.04, 1.04), MAGMA_SMALL(10, 30, 1, 3, 0.52, 0.52), CREEPER(5, 14, 20, 0, 0.6, 1.7);
        final double near, far, health, armor, wide, tall;
        final dev.chxis.zenithpilot.ground.Fight.Type type;
        Who(double near, double far, double health, double armor, double wide, double tall) {
            this.near = near;
            this.far = far;
            this.health = health;
            this.armor = armor;
            this.wide = wide;
            this.tall = tall;
            type = switch (name()) {
                case "ENDERMAN" -> dev.chxis.zenithpilot.ground.Fight.Type.ENDERMAN;
                case "WITHER_SKELETON" -> dev.chxis.zenithpilot.ground.Fight.Type.HARD;
                case "HOGLIN" -> dev.chxis.zenithpilot.ground.Fight.Type.HOGLIN;
                case "BLAZE", "SKELETON" -> dev.chxis.zenithpilot.ground.Fight.Type.ARCHER;
                case "ZOMBIE" -> dev.chxis.zenithpilot.ground.Fight.Type.USUAL;
                case "CREEPER" -> dev.chxis.zenithpilot.ground.Fight.Type.CREEPER;
                default -> null;
            };
        }
    }

    /** @param clear blocks around the place without any when it lands. They walk around then until they notice it, and otherwise come at once
     * @param many how many of them, @param totems in all, @param lag ticks each way, at most, on top of the one that everything takes */
    record Fight(Who who, int many, Gear gear, int totems, int lag, Place place, Tactic tactic, int clear) {
        Fight(Who who, int many, Gear gear, int totems, int lag) { this(who, many, gear, totems, lag, Place.OPEN, Tactic.FIGHTS); }
        Fight(Who who, int many, Gear gear, int totems, int lag, Place place, Tactic tactic) { this(who, many, gear, totems, lag, place, tactic, -1); }
    }

    /** Without an end, or a platform with nothing around it. */
    enum Place { OPEN, PLATFORM }

    /**
     * @param fights hits back, as the account does it
     * @param closes puts blocks all around itself when they come, and waits in there
     * @param again  comes back after five minutes too when its health was low, and does something else
     */
    record Tactic(boolean fights, boolean closes, boolean again) {
        static final Tactic BEFORE = new Tactic(false, false, false), AGAIN = new Tactic(false, false, true), CLOSES = new Tactic(false, true, true), FIGHTS = new Tactic(true, false, false), BOTH = new Tactic(true, false, true);
    }

    /** @param armor and its toughness without a chestplate, and what the enchantments take: 4 for each level of protection */
    record Gear(double armor, double tough, double protection) {
        static final Gear NETHERITE = new Gear(12, 9, 12), PLAIN = new Gear(12, 9, 0), DIAMOND = new Gear(12, 6, 0);
    }

    private static final class Mob {
        Who who;
        double x, y, z, toX, toY, toZ;
        int charge, step, rest, id, unhurt, air, hop, side;
        double health, lastHurt, vx, vz;
        boolean after;
        /** Where it was in the last ticks. */
        final ArrayDeque<double[]> was = new ArrayDeque<>();
    }

    private static final class Ball {
        double x, y, z, vx, vy, vz;
        boolean small;
        int age;
    }

    private static final class Told {
        int at;
        double health, extra;
        boolean burning, pop;
    }

    private static final int JOIN_WAIT = 40, TAKE_OFF = 20, HURT_TICKS = 60, OUT_AT = 8, OUTS_MAX = 3, KEPT = 2, THROUGH = 80, LONGEST = 6000;
    private static final double SEES = 24, NOTICES = 16;

    final World w;
    private final Random random;
    private final Gear gear;
    private final Fight f;
    private final dev.chxis.zenithpilot.ground.Fight fight = new dev.chxis.zenithpilot.ground.Fight();
    private int ids, struckAt = -100;
    int struck, missed, killed, closed;
    boolean met;
    private final List<Mob> mobs = new ArrayList<>();
    private final List<Ball> balls = new ArrayList<>();

    // the server
    double health = 20, extra, lastHurt;
    int unhurt, food = 20, totems, inHand = 1, handAt, fire, regen, proof, wither, inPortal, apples, enchanted;
    private double saturation = 10;
    int pops, hits, outs, tick, pushed;
    boolean dead, through, gone, fell, flew;
    String why = "", killer = "";

    // the account
    private Builder builder;
    private final Totems count = new Totems();
    private final ArrayDeque<Told> told = new ArrayDeque<>();
    private Told now = new Told();
    private int sinceJoin, sinceHurt = 1000, sinceApple = 1000, getting, eats, leavesAt = -1, minutes, working, waits, up;
    private boolean flees;
    private Care.Do meal = Care.Do.NOTHING;
    private double known = 20, knownExtra;
    private int sinceTotem = 1000;
    private boolean popped;

    Brawl(long seed, Fight f) {
        random = new Random(seed);
        gear = f.gear;
        this.f = f;
        totems = f.totems - 1;
        enchanted = 64;
        w = new World(f.place == Place.OPEN ? new Flat() : new Flat() {
            @Override public Kind at(int x, int y, int z) { return Math.max(Math.abs(x), Math.abs(z)) > 7 && y < 64 ? Kind.AIR : super.at(x, y, z); }
            @Override public int top(int x, int z) { return Math.max(Math.abs(x), Math.abs(z)) > 7 ? Integer.MIN_VALUE : super.top(x, z); }
        }, random);
        w.struck = this::struck;
        w.delay = random.nextInt(f.lag + 1);
        w.disturbed = true;
        w.stand(0.5, 64, 0.5);
        for (int i = 0; i < 5; i++) w.run(Act.look(0, 0));
        now.health = 20;
        sinceJoin = JOIN_WAIT;
        w.frame = Frame.near(w, Walk.feet(w), Frame.REACH);
        for (int i = 0; i < f.many; i++) {
            Mob m = mob(f.who);
            double a = random.nextDouble(6.283), d = f.clear < 0 ? random.nextDouble(f.who.near, f.who.far) : Math.sqrt(random.nextDouble(f.clear * f.clear, 48 * 48));
            m.x = w.x + Math.cos(a) * d;
            m.z = w.z + Math.sin(a) * d;
            m.y = flies(m) ? 64 + random.nextDouble(1, 14) : 64;
            wander(m);
            mobs.add(m);
        }
    }

    private Mob mob(Who who) {
        Mob m = new Mob();
        m.who = who;
        m.id = ids++;
        m.health = who.health;
        return m;
    }

    private double away(Mob m) { return Math.hypot(Math.hypot(m.x - w.x, m.z - w.z), m.y - w.y); }

    private static boolean flies(Mob m) { return m.who == Who.GHAST || m.who == Who.BLAZE; }

    Brawl run() {
        while (!dead && !through && !gone && !fell && !flew && tick < LONGEST) step();
        if (tick >= LONGEST) why = "still at it";
        return this;
    }

    private void step() {
        tick++;
        while (!told.isEmpty() && told.peek().at <= tick) {
            Told t = told.remove();
            popped |= t.pop;
            now = t;
        }
        Act act = account();
        w.run(act);
        if (w.y < 60) fell = true;
        server();
        if (leavesAt >= 0 && tick >= leavesAt && !dead) left();
    }

    // ---- the account ----

    private Act account() {
        if (leavesAt >= 0) return Act.still(w);
        sinceJoin++;
        sinceApple++;
        sinceHurt = now.health < known || now.extra > 0 && now.extra < knownExtra ? 0 : sinceHurt + 1;
        sinceTotem = popped ? 0 : sinceTotem + 1;
        knownExtra = now.extra;
        known = now.health;
        long ms = tick * 50L;
        if (popped) count.pop(ms, false);
        popped = false;
        count.tick(ms, totems + inHand, KEPT);
        if (count.out() != null) return leave(count.out(), 0);
        if (Walk.inTrouble(w)) {
            Act out = ++getting > 200 ? null : Walk.out(w);
            if (out == null) return leave("no way out of the fire", 0);
            meal = Care.Do.NOTHING;
            if (builder != null) builder.again();
            return out;
        }
        getting = 0;
        var body = new Care.Body((float) now.health, (float) now.extra, food, now.burning, false, !w.onGround, sinceHurt < HURT_TICKS, proof > 0);
        boolean heals = meal == Care.Do.APPLE || meal == Care.Do.ENCHANTED;
        boolean able = f.tactic.fights && (heals || now.health + now.extra >= dev.chxis.zenithpilot.ground.Fight.FIT) && totems + inHand > KEPT && dev.chxis.zenithpilot.ground.Fight.able(w, foes());
        boolean closing = f.tactic.closes && closed < 3 && now.health >= dev.chxis.zenithpilot.ground.Fight.FIT && !heals && closing();
        var next = Foot.next(new Foot.Now(body, new Care.Carried(20, apples, enchanted, 0), seen(able || f.tactic.closes && closed < 3), working, sinceJoin >= JOIN_WAIT, flees, w.onGround, builder == null || builder.calm(),
            (now.burning && proof == 0 || wither > 0) && mobs.stream().noneMatch(m -> away(m) < 16 || away(m) < Danger.SHOOTS && visible(m)), meal != Care.Do.NOTHING, true, OUT_AT, sinceApple, proof, count.shaken(ms), 0, true, false, sinceHurt, sinceTotem, able && !heals && fight.wants(w, foes()) || closing, dev.chxis.zenithpilot.ground.Fight.settled(w, foes()), dev.chxis.zenithpilot.ground.Fight.hard(w, foes())));
        switch (next.what()) {
            case LEAVE -> { return leave(next.why(), f.tactic.again && next.mob() ? Math.max(5, next.minutes()) : next.minutes()); }
            case FIGHT -> {
                builder = null;
                meal = Care.Do.NOTHING;
                return closing ? Act.still(w) : fight.tick(w, foes(), List.of());
            }
            case WAIT -> { return Act.still(w); }
            case MEAL -> {
                if (eat(next.meal())) {
                    if (builder != null) builder.again();
                    return Act.still(w);
                }
                if (next.heals() || sinceJoin < JOIN_WAIT) return Act.still(w);
            }
            default -> { }
        }
        // As the trip does it: through the portal if it burns, and otherwise off.
        if (flees && !w.frame.lit(w)) {
            if (++up > TAKE_OFF) flew = true;
            return Act.still(w);
        }
        working++;
        if (builder == null) {
            if (w.frame.left(w, Walk.feet(w)) || !w.frame.lit(w) && w.frame.wrong(w) != null && w.frame.done(w) == 0) {
                Frame other = Frame.near(w, Walk.feet(w), Frame.REACH);
                if (other == null) return leave("no level place any more", 0);
                w.frame = other;
            }
            builder = new Builder(w.frame, true, 6, 2);
        }
        if (builder.lights() && now.health < 19.5 && ++waits < 600) return Act.still(w);
        Act a = builder.tick(w, true);
        // The trip looks for another place then.
        if (builder.state() == Builder.State.FAILED) {
            why = builder.why();
            flees = true;
        }
        return a;
    }

    private boolean eat(Care.Do want) {
        if (meal == Care.Do.NOTHING) {
            if (want == Care.Do.NOTHING || want == Care.Do.FOOD && food >= 20) return false;
            meal = want;
            eats = 0;
        }
        if (++eats < 36) return true;
        switch (meal) {
            case FOOD -> { food = Math.min(20, food + 8); saturation = Math.min(food, saturation + 12); }
            case APPLE -> { apples--; extra = Math.max(extra, 4); regen = Math.max(regen, 100); }
            case ENCHANTED -> { enchanted--; extra = 16; regen = Math.max(regen, 400); proof = 6000; }
            default -> { }
        }
        if (meal != Care.Do.FOOD) sinceApple = 0;
        meal = Care.Do.NOTHING;
        return true;
    }

    /** Those near enough for hitting back, where the account sees them: a moment late. */
    private List<dev.chxis.zenithpilot.ground.Fight.Foe> foes() {
        List<dev.chxis.zenithpilot.ground.Fight.Foe> all = new ArrayList<>();
        for (Mob m : mobs) {
            if (m.who.type == null) continue;
            double[] at = m.was.peekFirst() == null ? new double[]{m.x, m.y, m.z} : m.was.peekFirst();
            var foe = new dev.chxis.zenithpilot.ground.Fight.Foe(m.id, m.who.type, at[0], at[1], at[2], m.who.wide, m.who.tall);
            double d = dev.chxis.zenithpilot.ground.Fight.away(w, foe);
            if (d < SEES && (d < 4 || visible(m))) all.add(foe);
        }
        return all;
    }

    private int nextPut, shut;

    /** Two blocks high on all four sides, one after the other. In there it waits until an enderman has calmed down and the others have forgotten it. */
    private boolean closing() {
        Cell feet = Walk.feet(w);
        boolean near = foes().stream().anyMatch(o -> dev.chxis.zenithpilot.ground.Fight.away(w, o) < 12);
        if (shut == 0 && !near && nextPut == 0) return false;
        if (nextPut == 0) nextPut = tick + 6;
        Cell missing = null;
        for (int up = 0; up < 2 && missing == null; up++) for (Side s : Side.FLAT) if (missing == null && !w.real(feet.to(s).up(up)).full()) missing = feet.to(s).up(up);
        if (missing == null) {
            if (++shut < 800) return true;
            closed++;
            shut = nextPut = 0;
            mobs.removeIf(m -> m.who == Who.ENDERMAN);
            for (Mob m : mobs) {
                double a = random.nextDouble(6.283), d = random.nextDouble(3, 20);
                m.x = w.x + Math.cos(a) * d;
                m.z = w.z + Math.sin(a) * d;
            }
            return false;
        }
        shut = Math.max(shut, 1);
        if (tick < nextPut) return true;
        nextPut = tick + 7 + random.nextInt(2 * w.delay + 1);
        Cell c = missing;
        if (mobs.stream().noneMatch(m -> Math.abs(m.x - c.middleX()) < 0.5 + m.who.wide / 2 && Math.abs(m.z - c.middleZ()) < 0.5 + m.who.wide / 2) && !Reach.overlaps(c, w.x, w.y, w.z)) w.set(c, Kind.BLOCK);
        return true;
    }

    private boolean enclosed() {
        Cell feet = Cell.at(w.x, w.y + 0.01, w.z);
        for (Side s : Side.FLAT) if (!w.real(feet.to(s)).full() || !w.real(feet.to(s).up(1)).full()) return false;
        return true;
    }

    private Danger.Seen seen(boolean fights) {
        double creeper = Double.POSITIVE_INFINITY, archer = creeper, other = creeper;
        for (Mob m : mobs) {
            double d = Math.hypot(Math.hypot(m.x - w.x, m.z - w.z), m.y - w.y);
            if (m.who == Who.ENDERMAN && !f.tactic.fights || !visible(m)) continue;
            if (d <= SEES && (flies(m) || m.who == Who.SKELETON)) archer = Math.min(archer, d);
            else if (d <= SEES && m.who == Who.CREEPER && !fights) creeper = Math.min(creeper, d);
            else if (d <= SEES && !(fights && m.who.type != null)) other = Math.min(other, d);
        }
        return new Danger.Seen(creeper, archer, other, 0, 6000, false, false);
    }

    private Act leave(String text, int minutes) {
        why = text;
        this.minutes = minutes;
        leavesAt = tick + 1 + random.nextInt(w.delay + 1);
        return Act.still(w);
    }

    /** Whoever attacks stays where it is while nobody is there. */
    private void left() {
        leavesAt = -1;
        if (minutes == 0 || ++outs > OUTS_MAX) {
            gone = true;
            return;
        }
        w.cut(false);
        balls.clear();
        told.clear();
        count.reset();
        builder = null;
        meal = Care.Do.NOTHING;
        sinceJoin = up = 0;
        flees = true;
        fight.reset();
        nextPut = shut = 0;
        sinceHurt = 1000;
        popped = false;
        now = new Told();
        now.health = known = health;
        now.extra = extra;
        for (Mob m : mobs) {
            m.after = false;
            m.was.clear();
            m.charge = m.step = 0;
        }
    }

    // ---- the server ----

    private void server() {
        if (unhurt > 0) unhurt--;
        if (proof > 0) proof--;
        if (inHand == 0 && totems > 0 && tick >= handAt) {
            inHand = 1;
            totems--;
        }
        if (regen > 0 && regen-- % 25 == 0) health = Math.min(20, health + 1);
        if (health < 20 && food >= 18) {
            if (saturation > 0 && tick % 10 == 0) {
                health = Math.min(20, health + Math.min(saturation, 6) / 6);
                saturation = Math.max(0, saturation - 1.5);
            } else if (tick % 80 == 0) {
                health = Math.min(20, health + 1);
                food--;
            }
        }
        Cell feet = Cell.at(w.x, w.y + 0.01, w.z);
        if (w.real(feet) == Kind.FIRE || w.real(feet.up(1)) == Kind.FIRE) {
            fire = Math.max(fire, 160);
            if (proof == 0) hurt(1, 1, "fire");
        }
        if (fire > 0 && fire-- % 20 == 0 && proof == 0) hurt(1, 1, "fire");
        if (wither > 0 && wither-- % 40 == 0) hurt(1, 1, "wither");
        for (Mob m : new ArrayList<>(mobs)) {
            act(m);
            m.was.add(new double[]{m.x, m.y, m.z});
            if (m.was.size() > 1 + w.delay) m.was.remove();
        }
        for (Ball b : new ArrayList<>(balls)) fly(b);
        inPortal = w.real(feet) == Kind.PORTAL ? inPortal + 1 : 0;
        if (inPortal > THROUGH) through = true;
        tell(false);
    }

    private void tell(boolean pop) {
        Told t = new Told();
        t.at = Math.max(told.isEmpty() ? 0 : told.peekLast().at, tick + 1 + random.nextInt(w.delay + 1));
        t.health = health;
        t.extra = extra;
        t.burning = fire > 0;
        t.pop = pop;
        told.add(t);
    }

    /** @param raw before armor, on hard */
    private void hurt(double raw, double armored, String by) {
        double f = raw;
        if (unhurt > 10) {
            if (raw <= lastHurt) return;
            f = raw - lastHurt;
        } else unhurt = 20;
        lastHurt = raw;
        if (armored == 0) f *= 1 - Math.clamp(gear.armor - f / (2 + gear.tough / 4), gear.armor * 0.2, 20) / 25;
        f *= 1 - gear.protection / 25;
        double left = Math.max(0, f - extra);
        extra -= f - left;
        health -= left;
        if (armored == 0) hits++;
        if (health > 0 || dead) return;
        if (inHand == 0) {
            dead = true;
            killer = by;
            return;
        }
        inHand = 0;
        handAt = tick + 2 + 2 * w.delay + random.nextInt(4);
        pops++;
        health = 1;
        extra = 8;
        regen = 900;
        proof = 800;
        fire = wither = 0;
        tell(true);
    }

    private void wander(Mob m) {
        m.toX = m.x + random.nextDouble(-16, 16);
        m.toY = Math.clamp(m.y + random.nextDouble(-16, 16), 66, 84);
        m.toZ = m.z + random.nextDouble(-16, 16);
    }

    private void act(Mob m) {
        double dx = w.x - m.x, dy = w.y - m.y, dz = w.z - m.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        boolean sees = visible(m);
        switch (m.who) {
            case GHAST -> {
                double tx = m.toX - m.x, ty = m.toY - m.y, tz = m.toZ - m.z, far = Math.sqrt(tx * tx + ty * ty + tz * tz);
                if (far < 1 || random.nextInt(200) == 0) wander(m);
                else {
                    m.x += tx / far * 0.12;
                    m.y += ty / far * 0.12;
                    m.z += tz / far * 0.12;
                }
                if (!m.after && sees && Math.abs(dy) <= 4 && d < 100 && random.nextInt(10) == 0) m.after = true;
                if (!m.after) return;
                if (d < 64 && sees) {
                    if (++m.charge == 20) {
                        m.charge = -40;
                        double sx = m.x + dx / Math.hypot(dx, dz) * 4, sz = m.z + dz / Math.hypot(dx, dz) * 4;
                        shoot(sx, m.y + 2.5, sz, w.x - sx, w.y + 0.9 - m.y - 2.5, w.z - sz, false);
                    }
                } else if (m.charge > 0) m.charge--;
            }
            case BLAZE -> {
                if (thrown(m) || m.rest-- > 0 || !sees || d >= 48) return;
                if (++m.step == 1) m.rest = 60;
                else if (m.step <= 4) m.rest = 6;
                else {
                    m.rest = 100;
                    m.step = 0;
                }
                double h = 2.297 * Math.sqrt(d) * 0.5;
                if (m.step > 1) shoot(m.x, m.y + 1.4, m.z, dx + h * (random.nextDouble() - random.nextDouble()), dy, dz + h * (random.nextDouble() - random.nextDouble()), true);
            }
            case ENDERMAN -> walk(m, d, 0.44, 10.5);
            case WITHER_SKELETON -> { if (walk(m, d, 0.198, 12)) wither = 200; }
            case ZOMBIE -> walk(m, d, 0.117, 4.5);
            case HOGLIN -> walk(m, d, 0.198, 9);
            case MAGMA_CUBE -> hop(m, d, 9);
            case MAGMA_MIDDLE -> hop(m, d, 6);
            case MAGMA_SMALL -> hop(m, d, 4.5);
            case SKELETON -> {
                if (thrown(m) || !sees) return;
                if (d > 15) walk(m, d, 0.138, 0);
                else if (++m.charge >= 40) {
                    m.charge = 0;
                    if (random.nextInt(4) > 0) hurt(6, 0, "skeleton");
                }
            }
            case CREEPER -> {
                // It goes on swelling while it flies from a hit.
                boolean air = thrown(m);
                if (m.charge > 0 || d < 3) m.charge = Math.max(0, m.charge + (d > 7 || !sees ? -1 : 1));
                else if (!air) walk(m, d, 0.138, 0);
                if (m.charge < 30) return;
                explode(m.x, m.y, m.z, 3, "creeper");
                mobs.remove(m);
            }
        }
    }

    private boolean walk(Mob m, double d, double speed, double damage) {
        m.rest--;
        if (thrown(m)) return false;
        if (f.clear >= 0 && !m.after) {
            if (d < NOTICES && visible(m)) m.after = true;
            // Now and then they walk somewhere.
            else if (m.charge > 0) {
                m.charge--;
                double far = Math.max(1, Math.hypot(m.toX - m.x, m.toZ - m.z));
                m.x += (m.toX - m.x) / far * speed;
                m.z += (m.toZ - m.z) / far * speed;
            } else if (random.nextInt(120) == 0) {
                m.charge = 60;
                wander(m);
            }
            if (!m.after) return false;
            met = true;
        }
        boolean shut = enclosed();
        if (d > (shut ? 1.9 : 1)) {
            double v = Math.min(speed, d - 0.9), mx = (w.x - m.x) / d * v, mz = (w.z - m.z) / d * v;
            if (m.side != 0) { // around something
                double turn = mx;
                mx = -mz * Math.signum(m.side);
                mz = turn * Math.signum(m.side);
                m.side -= Integer.signum(m.side);
            }
            boolean x = !w.real(Cell.at(m.x + mx, m.y + 0.01, m.z)).full(), z = !w.real(Cell.at(m.x, m.y + 0.01, m.z + mz)).full();
            if (x) m.x += mx;
            if (z) m.z += mz;
            if ((!x || !z) && m.side == 0) m.side = random.nextBoolean() ? 15 : -15;
        }
        if (shut || damage == 0 || m.rest > 0 || !touches(m) || !visible(m)) return false;
        m.rest = 20;
        hurt(damage, 0, m.who.name().toLowerCase(Locale.ROOT));
        push((w.x - m.x) / Math.max(d, 0.1) * 0.28, 0.28, (w.z - m.z) / Math.max(d, 0.1) * 0.28);
        return true;
    }

    /** Mobs reach 0.83 blocks out of their body. */
    private boolean touches(Mob m) {
        double r = m.who.wide / 2 + 0.3 + 0.828;
        return Math.abs(m.x - w.x) < r && Math.abs(m.z - w.z) < r && m.y < w.y + 1.8 && m.y + m.who.tall > w.y;
    }

    /** Still in the air from a hit. */
    private boolean thrown(Mob m) {
        if (m.unhurt > 0) m.unhurt--;
        if (m.air <= 0) return false;
        m.air--;
        m.x += m.vx;
        m.z += m.vz;
        m.vx *= 0.91;
        m.vz *= 0.91;
        return true;
    }

    private void hop(Mob m, double d, double damage) {
        if (!thrown(m)) {
            if (--m.hop <= 0) m.hop = (10 + random.nextInt(20)) * 4 / 3 + 10;
            if (m.hop <= 10 && d > 0.5 && !enclosed()) {
                double v = Math.min(0.3, d);
                m.x += (w.x - m.x) / d * v;
                m.z += (w.z - m.z) / d * v;
            }
        }
        if (touches(m) && !enclosed() && unhurt <= 10) hurt(damage, 0, "magma cube");
    }

    /** A hit got to the server. */
    private void struck(int id) {
        for (Mob m : new ArrayList<>(mobs)) if (m.id == id) {
            var foe = new dev.chxis.zenithpilot.ground.Fight.Foe(id, m.who.type, m.x, m.y, m.z, m.who.wide, m.who.tall);
            if (dev.chxis.zenithpilot.ground.Fight.away(w, foe) > 3.3) {
                missed++;
                return;
            }
            struck++;
            double g = Math.clamp((tick - struckAt + 0.5) / 12.5, 0, 1);
            struckAt = tick;
            wound(m, 8 * (0.2 + g * g * 0.8), w.x, w.z);
            if (g > 0.9 && w.onGround) for (Mob o : new ArrayList<>(mobs)) {
                double r = (o.who.wide + m.who.wide) / 2 + 1;
                if (o != m && Math.abs(o.x - m.x) < r && Math.abs(o.z - m.z) < r && away(o) < 3) wound(o, 1, w.x, w.z);
            }
        }
    }

    private void wound(Mob m, double raw, double fromX, double fromZ) {
        double full = raw;
        if (m.unhurt > 10) {
            if (raw <= m.lastHurt) return;
            raw -= m.lastHurt;
        }
        boolean fresh = m.unhurt <= 10;
        m.lastHurt = full;
        if (fresh) m.unhurt = 20;
        m.health -= raw * (1 - Math.clamp(m.who.armor - raw / 2, m.who.armor * 0.2, 20) / 25);
        if (m.health <= 0) {
            mobs.remove(m);
            killed++;
            Who small = m.who == Who.MAGMA_CUBE ? Who.MAGMA_MIDDLE : m.who == Who.MAGMA_MIDDLE ? Who.MAGMA_SMALL : null;
            for (int i = random.nextInt(2, 5); small != null && i > 0; i--) {
                Mob n = mob(small);
                n.x = m.x + random.nextDouble(-1, 1);
                n.y = 64;
                n.z = m.z + random.nextDouble(-1, 1);
                mobs.add(n);
            }
            return;
        }
        if (!fresh) return;
        double d = Math.max(0.1, Math.hypot(m.x - fromX, m.z - fromZ)), v = m.who == Who.HOGLIN ? 0.16 : 0.4;
        m.vx = m.vx / 2 + (m.x - fromX) / d * v;
        m.vz = m.vz / 2 + (m.z - fromZ) / d * v;
        m.air = m.who == Who.HOGLIN ? 5 : 11;
    }

    private void push(double x, double y, double z) {
        w.vx += x;
        w.vy = Math.min(0.4, w.vy + y);
        w.vz += z;
        w.onGround = false;
        pushed++;
    }

    private void shoot(double x, double y, double z, double dx, double dy, double dz, boolean small) {
        Ball b = new Ball();
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        b.x = x;
        b.y = y;
        b.z = z;
        b.vx = dx / d * 0.1;
        b.vy = dy / d * 0.1;
        b.vz = dz / d * 0.1;
        b.small = small;
        balls.add(b);
    }

    private void fly(Ball b) {
        double v = Math.sqrt(b.vx * b.vx + b.vy * b.vy + b.vz * b.vz), f = (v + 0.1) * 0.95 / v;
        b.vx *= f;
        b.vy *= f;
        b.vz *= f;
        for (int i = 0; i < 20; i++) {
            b.x += b.vx / 20;
            b.y += b.vy / 20;
            b.z += b.vz / 20;
            boolean body = Math.abs(b.x - w.x) < 0.6 && Math.abs(b.z - w.z) < 0.6 && b.y > w.y - 0.3 && b.y < w.y + 2.1;
            Kind k = w.real(Cell.at(b.x, b.y, b.z));
            if (!body && !k.full() && k != Kind.PART) continue;
            balls.remove(b);
            if (body && b.small) {
                if (proof == 0) {
                    fire = Math.max(fire, 100);
                    hurt(7.5, 0, "blaze");
                }
                return;
            }
            if (b.small) return;
            if (body) {
                hurt(9, 0, "ghast");
                push(b.vx * 0.15, 0.28, b.vz * 0.15);
            }
            explode(b.x - b.vx / 20, b.y - b.vy / 20, b.z - b.vz / 20, 1, "ghast");
            return;
        }
        if (++b.age > 200) balls.remove(b);
    }

    private void explode(double x, double y, double z, double power, String by) {
        double d = Math.sqrt(sq(w.x - x) + sq(w.y - y) + sq(w.z - z)) / (2 * power);
        if (d <= 1) {
            int open = 0;
            for (int i = 0; i < 9; i++) if (clear(x, y, z, w.x, w.y + 0.1 + i * 0.2, w.z)) open++;
            double e = (1 - d) * open / 9, ex = w.x - x, ey = w.eye() - y, ez = w.z - z, far = Math.max(0.01, Math.sqrt(ex * ex + ey * ey + ez * ez));
            hurt(((e * e + e) / 2 * 7 * 2 * power + 1) * 1.5, 0, by);
            push(ex / far * e, ey / far * e, ez / far * e);
        }
        int r = (int) Math.ceil(power);
        Cell c = Cell.at(x, y, z);
        List<Cell> open = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) for (int dz = -r; dz <= r; dz++) {
            Cell o = c.add(dx, dy, dz);
            Kind k = w.real(o);
            if (Math.sqrt(sq(o.middleX() - x) + sq(o.y() + 0.5 - y) + sq(o.middleZ() - z)) > power * 1.2 || k == Kind.OBSIDIAN) continue;
            if (k == Kind.PORTAL) for (int[] i : Frame.INSIDE) if (w.real(w.frame.cell(i)) == Kind.PORTAL) w.set(w.frame.cell(i), Kind.AIR);
            if (k != Kind.AIR) w.set(o, Kind.AIR);
            open.add(o);
        }
        if (power == 1) for (Cell o : open) if (random.nextInt(3) == 0 && w.real(o.up(-1)).full()) w.set(o, Kind.FIRE);
    }

    private static double sq(double v) { return v * v; }

    private boolean visible(Mob m) { return clear(m.x, m.y + (m.who == Who.GHAST ? 2.6 : 1.5), m.z, w.x, w.eye(), w.z); }

    private boolean clear(double x, double y, double z, double tx, double ty, double tz) {
        double d = Math.sqrt(sq(tx - x) + sq(ty - y) + sq(tz - z));
        int steps = (int) Math.ceil(3 * d);
        for (int i = 1; i < steps; i++) if (w.real(Cell.at(x + (tx - x) * i / steps, y + (ty - y) * i / steps, z + (tz - z) * i / steps)).full()) return false;
        return true;
    }

    // ---- many of them ----

    static final class Sum {
        int runs, deaths, through, flew, gone, fell, pops, twice, met, outs, apples, struck, missed, killed;
        long ticks;
        long firstDeath = -1;
        final java.util.Map<String, Integer> killers = new java.util.TreeMap<>(), why = new java.util.TreeMap<>();

        @Override public String toString() {
            return String.format(Locale.ROOT, "%d runs: %d dead (first seed %d) %s, %d through, %d flew off, %d left for good, %d fell, %d totems, %d runs with 2 or more; %s", runs, deaths, firstDeath, killers, through, flew, gone, fell, pops, twice, why);
        }
    }

    static Sum many(Fight f, int runs) {
        Sum s = new Sum();
        for (long seed = 0; seed < runs; seed++) {
            Brawl a = new Brawl(seed, f).run();
            s.runs++;
            s.pops += a.pops;
            s.outs += a.outs;
            if (a.met) s.met++;
            s.apples += 64 - a.enchanted;
            s.struck += a.struck;
            s.missed += a.missed;
            s.killed += a.killed;
            s.ticks += a.tick;
            if (a.pops > 1) s.twice++;
            if (a.dead) {
                s.deaths++;
                if (s.firstDeath < 0) s.firstDeath = seed;
                s.killers.merge(a.killer, 1, Integer::sum);
            } else if (a.through) s.through++;
            else if (a.flew) s.flew++;
            else if (a.fell) s.fell++;
            else {
                s.gone++;
                s.why.merge(a.why.replaceAll("\\d+", "N"), 1, Integer::sum);
            }
        }
        return s;
    }

    /** How often one of them notices it while it builds. @param a runs, how many of them within 48 blocks at most */
    static final class Looks {
        public static void main(String[] a) {
            for (int many = 1; many <= Integer.parseInt(a[1]); many++) for (int clear : new int[]{0, 16, 24, 32, 40}) {
                Sum s = many(new Fight(Who.WITHER_SKELETON, many, Gear.NETHERITE, 4, 2, Place.OPEN, Tactic.FIGHTS, clear), Integer.parseInt(a[0]));
                System.out.printf(Locale.ROOT, "%d around, none within %2d: %3d%% met one, %d through, %d flew, %d for good, %d dead, %d totems%n", many, clear, 100 * s.met / s.runs, s.through, s.flew, s.gone, s.deaths, s.pops);
            }
        }
    }

    /** @param a runs, who or all, how many of them at most, totems, lag */
    public static void main(String[] a) {
        int runs = Integer.parseInt(a[0]), most = Integer.parseInt(a[2]), totems = Integer.parseInt(a[3]), lag = Integer.parseInt(a[4]);
        var tactics = new java.util.LinkedHashMap<String, Tactic>();
        tactics.put("before", Tactic.BEFORE);
        tactics.put("comes back", Tactic.AGAIN);
        tactics.put("closes in", Tactic.CLOSES);
        tactics.put("fights", Tactic.FIGHTS);
        tactics.put("fights, comes back", Tactic.BOTH);
        for (Place place : Place.values()) for (Who who : Who.values()) if (a[1].equals("all") || java.util.List.of(a[1].split(",")).contains(who.name())) for (int many = 1; many <= most; many++) for (Gear gear : new Gear[]{Gear.NETHERITE, Gear.PLAIN}) for (var t : tactics.entrySet()) if (a.length < 6 || java.util.List.of(a[5].split(";")).contains(t.getKey())) {
            Sum s = many(new Fight(who, many, gear, totems, lag, place, t.getValue()), runs);
            System.out.printf(Locale.ROOT, "%-8s %d %-15s %s %-19s through %3d flew %3d for good %3d dead %d fell %d totems %d outs %.1f apples %.1f %.0fs hits %.1f missed %.1f killed %.1f %s%n", place, many, who, gear == Gear.PLAIN ? "plain" : "prot4", t.getKey(),
                s.through, s.flew, s.gone, s.deaths, s.fell, s.pops, s.outs / (double) runs, s.apples / (double) runs, s.ticks / 20.0 / runs, s.struck / (double) runs, s.missed / (double) runs, s.killed / (double) runs, s.why);
        }
    }
}
