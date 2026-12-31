package dev.chxis.zenithpilot.ground;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Builds a portal in the nether while something attacks, to see whether that kills the account. Builder, Foot, Care, Danger, Totems,
 * Cover and the way out of a fire are the real ones. {@link Rules#NOW} is what GroundWork does. The others are orders that were
 * tried before {@link Foot} was there, {@link Rules#SAFE} is the one it was made after. With
 * {@link Rules#WIDE} it also leaves for whatever could shoot at it from far away. Damage, ranges and pauses of
 * the mobs are those of the game on hard, their ways are simpler. A slow server isn't in here: it slows the mobs down too.
 */
final class Ambush {
    enum Who {
        GHAST(21, 60), BLAZE(21, 47), ENDERMAN(10, 30), WITHER_SKELETON(10, 30), CREEPER(5, 14), WITHER(21, 38);
        final double near, far;
        Who(double near, double far) {
            this.near = near;
            this.far = far;
        }
    }

    /** @param many how many of them, @param totems in all, @param lag ticks each way, at most, on top of the one that everything takes */
    record Fight(Who who, int many, Gear gear, int totems, int lag) { }

    /**
     * What GroundWork does.
     * @param always    looks at the health in every tick, also while a block is on its way
     * @param ghast     blocks at which it leaves because of a ghast it sees
     * @param blaze     the same for a blaze
     * @param blind     sees no danger until it is ready, after a login or a portal
     * @param endures   stays and eats after a totem, although something still hits it
     */
    record Rules(boolean always, int ghast, int blaze, boolean blind, boolean endures) {
        static final Rules NOW = new Rules(false, 20, 20, true, true), SAFE = new Rules(true, 20, 20, false, false), WIDE = new Rules(true, 64, 48, false, false);
        /** Only one part of it each. */
        static final Rules ALWAYS = new Rules(true, 20, 20, true, true), SEES = new Rules(false, 20, 20, false, true);
        static final java.util.Map<String, Rules> ALL = new java.util.TreeMap<>(java.util.Map.of("now", NOW, "safe", SAFE, "wide", WIDE, "only health always", ALWAYS, "only looks at once", SEES));
    }

    /**
     * What it does about ghasts, only here so far.
     * @param pace   ticks from one block to the next, at least
     * @param close  before it lights the portal it puts blocks that no fireball breaks in front of and behind it, from the inside
     * @param repair fills up what was blown out of the ground
     * @param reach  hits fireballs back when they are this near, or 0. The game allows 6 blocks, someone who watches for cheats 3
     */
    record Tactic(int pace, boolean close, boolean repair, double reach) {
        static final Tactic NONE = new Tactic(6, false, false, 0);
    }

    /** @param armor and its toughness without a chestplate, and what the enchantments take: 4 for each level of protection */
    record Gear(double armor, double tough, double protection) {
        static final Gear NETHERITE = new Gear(12, 9, 12), PLAIN = new Gear(12, 9, 0), DIAMOND = new Gear(12, 6, 0);
    }

    private static final class Mob {
        Who who;
        double x, y, z, toX, toY, toZ;
        int charge, step, rest;
        boolean after;
    }

    private static final class Ball {
        double x, y, z, vx, vy, vz;
        boolean small, tried, skull;
        int age, early;
        Mob from;
    }

    private static final class Told {
        int at;
        double health, extra;
        boolean burning, pop;
    }

    private static final int JOIN_WAIT = 40, HURT_TICKS = 60, OUT_AT = 8, OUTS_MAX = 3, KEPT = 2, THROUGH = 80, LONGEST = 6000;
    private static final double SEES = 24;

    final World w;
    private final Random random;
    private final Rules rules;
    private final Tactic tactic;
    /** When it may put the next one into a hole. */
    private int nextPut, putAt = Integer.MAX_VALUE;
    private Cell puts;
    private Kind putKind;
    int blocks, back, killed;
    private final Gear gear;
    private final List<Mob> mobs = new ArrayList<>();
    private final List<Ball> balls = new ArrayList<>();

    // the server
    double health = 20, extra, lastHurt;
    int unhurt, food = 20, totems, inHand = 1, handAt, fire, regen, proof, wither, inPortal, apples, enchanted;
    private double saturation = 10;
    int pops, hits, outs, tick, pushed, putOut, witherEvery = 40;
    boolean dead, through, gone, fell;
    String why = "", killer = "";

    // the account
    private Builder builder;
    private final Totems count = new Totems();
    private final ArrayDeque<Told> told = new ArrayDeque<>();
    private Told now = new Told();
    private int sinceJoin, sinceHurt = 1000, sinceApple = 1000, getting, eats, leavesAt = -1, minutes, working, waits;
    private Care.Do meal = Care.Do.NOTHING;
    private double known = 20;
    private boolean popped;

    /** As it is now, with a few apples of both kinds. */
    Ambush(long seed, Fight f) {
        this(seed, f, Rules.NOW);
        apples = enchanted = 4;
    }

    Ambush(long seed, Fight f, Rules rules) { this(seed, f, rules, Tactic.NONE); }

    Ambush(long seed, Fight f, Rules rules, Tactic tactic) {
        this.tactic = tactic;
        random = new Random(seed);
        this.rules = rules;
        gear = f.gear;
        totems = f.totems - 1;
        apples = 0;
        enchanted = 64;
        w = new World(new Flat(), random);
        w.delay = random.nextInt(f.lag + 1);
        w.disturbed = true;
        w.stand(0.5, 64, 0.5);
        for (int i = 0; i < 5; i++) w.run(Act.look(0, 0));
        now.health = 20;
        sinceJoin = JOIN_WAIT;
        w.frame = Frame.near(w, Walk.feet(w), Frame.REACH);
        for (int i = 0; i < f.many; i++) {
            Mob m = new Mob();
            m.who = f.who;
            double a = random.nextDouble(6.283), d = random.nextDouble(f.who.near, f.who.far);
            m.x = w.x + Math.cos(a) * d;
            m.z = w.z + Math.sin(a) * d;
            m.y = flies(m) ? 64 + random.nextDouble(1, 14) : 64;
            wander(m);
            mobs.add(m);
        }
    }

    private static boolean flies(Mob m) { return m.who == Who.GHAST || m.who == Who.BLAZE || m.who == Who.WITHER; }

    Ambush run() {
        while (!dead && !through && !gone && !fell && tick < LONGEST) step();
        if (tick >= LONGEST) why = "still at it" + (Walk.inTrouble(w) ? " in the fire" : builder == null ? " without builder" : w.frame.lit(w) ? " lit" : "") + (putOut > 0 ? ", portal put out before" : "") + (now.health < 19.5 ? ", hurt" : "");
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

    // ---- the account, in the order of GroundWork.foot ----

    private Act account() {
        if (leavesAt >= 0) return Act.still(w);
        sinceJoin++;
        sinceApple++;
        sinceHurt = now.health < known ? 0 : sinceHurt + 1;
        known = now.health;
        long ms = tick * 50L;
        again = popped && (rules == Rules.NOW || count.shaken(ms));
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
        if (rules == Rules.NOW) return real(ms);
        boolean ready = sinceJoin >= JOIN_WAIT;
        if (!ready && rules.blind) return Act.still(w);
        var danger = Danger.check(seen(), working);
        if (danger != null) return leave(danger.why(), danger.minutes());
        for (Mob m : mobs) if (rules != Rules.NOW && m.who == Who.WITHER && Math.hypot(Math.hypot(m.x - w.x, m.z - w.z), m.y - w.y) < 40) return leave("a wither is near", 5);
        if (!rules.endures && (again || count.shaken(ms) && sinceHurt == 0 && now.health < 20 && sinceShaken > 10)) return leave("something still hits it after a totem", 5);
        sinceShaken = count.shaken(ms) ? sinceShaken + 1 : 0;
        if (rules.always && now.health <= OUT_AT && sinceHurt < HURT_TICKS && !count.shaken(ms)) return leave("health in between", 0);
        if (!ready) return Act.still(w);

        boolean calm = builder == null || builder.calm();
        if (meal != Care.Do.NOTHING || w.onGround && calm) {
            var body = new Care.Body((float) now.health, (float) now.extra, food, now.burning, false, !w.onGround, sinceHurt < HURT_TICKS, proof > 0);
            var bag = new Care.Carried(20, apples, enchanted, 0);
            var want = Care.nether(body, bag, OUT_AT, sinceApple, proof);
            if (want == Care.Do.OUT && count.shaken(ms)) want = enchanted > 0 ? Care.Do.ENCHANTED : apples > 0 ? Care.Do.APPLE : Care.Do.NOTHING;
            if (want == Care.Do.OUT) return leave("health was " + Math.round(now.health), 0);
            if (eat(want)) {
                if (builder != null) builder.again();
                return Act.still(w);
            }
            if (count.shaken(ms) && now.health < 19.5) return Act.still(w);
        }
        working++;
        if (repairs > 0) {
            if (hole()) return Act.still(w);
            repairs = 0;
        }
        if (builder == null) {
            if (!w.frame.lit(w) && w.frame.wrong(w) != null && w.frame.done(w) == 0) {
                Frame other = Frame.near(w, Walk.feet(w), Frame.REACH);
                if (other == null) return leave("no level place any more", 0);
                w.frame = other;
            }
            builder = new Builder(w.frame, true, tactic.pace, 0);
        }
        if (tactic.close && builder.lights() && !w.frame.lit(w)) {
            if (cover == null) cover = new Cover(w.frame, Cover.CELLS, tactic.pace, AIR_PACE);
            if (!cover.done()) return cover.tick(w);
        }
        if (builder.lights() && now.health < 19.5 && ++waits < 600) return Act.still(w);
        return build();
    }

    private static final int AIR_PACE = 10;
    private Cover cover;

    private Act build() {
        // It lights one again that a fireball has put out.
        if (builder.state() == Builder.State.DONE && !w.frame.lit(w)) builder = new Builder(w.frame, true, tactic.pace, 0);
        Act a = builder.tick(w, true);
        if (builder.state() != Builder.State.FAILED) return a;
        if (!tactic.repair) return leave(builder.why(), 0);
        builder = null;
        repairs = 1;
        return a;
    }

    /** Ticks from the end of the wait until it is off the ground, and until it no longer counts as back. */
    static final int TAKE_OFF = Integer.getInteger("takeoff", 20), BACK = Integer.getInteger("back", 600);
    private boolean flees, flew;
    private int up, sinceTotem = 1000;
    private double knownExtra;

    private Act real(long ms) {
        sinceTotem = again ? 0 : sinceTotem + 1;
        if (now.extra > 0 && now.extra < knownExtra) sinceHurt = 0;
        knownExtra = now.extra;
        boolean near = mobs.stream().anyMatch(m -> { double d = Math.hypot(Math.hypot(m.x - w.x, m.z - w.z), m.y - w.y); return d < 16 || d < 64 && visible(m); });
        var body = new Care.Body((float) now.health, (float) now.extra, food, now.burning, false, !w.onGround, sinceHurt < HURT_TICKS, proof > 0);
        var next = Foot.next(new Foot.Now(body, new Care.Carried(20, apples, enchanted, 0), seen(), working, sinceJoin >= JOIN_WAIT, flees && sinceJoin < BACK ? Danger.Stay.BACK : Danger.Stay.NEW, w.onGround, builder == null || builder.calm(),
            (now.burning && proof == 0 || wither > 0) && !near, meal != Care.Do.NOTHING, true, OUT_AT, sinceApple, proof, count.shaken(ms), 0, true, false, sinceHurt, sinceTotem, false, false, 0));
        switch (next.what()) {
            case LEAVE -> { return leave(next.why(), next.minutes()); }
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
        if (flees && !w.frame.lit(w)) {
            if (++up > TAKE_OFF) flew = through = true;
            return Act.still(w);
        }
        working++;
        if (builder == null) {
            if (!w.frame.lit(w) && w.frame.wrong(w) != null && w.frame.done(w) == 0) {
                Frame other = Frame.near(w, Walk.feet(w), Frame.REACH);
                if (other == null) return leave("no level place any more", 0);
                w.frame = other;
            }
            builder = new Builder(w.frame, true, tactic.pace, 0);
        }
        if (builder.lights() && now.health < 19.5 && ++waits < 600) return Act.still(w);
        return build();
    }

    private boolean again;
    private int sinceShaken, repairs;

    /** One block after the other, as fast as the builder does it. @return whether something is still missing */
    private boolean put(List<Cell> cells, Kind kind) {
        for (Cell c : cells) {
            Kind k = w.at(c);
            if (k == kind || k.full() || Reach.overlaps(c, w.x, w.y, w.z)) continue;
            if (tick < nextPut) return true;
            nextPut = tick + tactic.pace + 2 + random.nextInt(2 * w.delay + 1);
            puts = c;
            putKind = kind;
            putAt = tick + 1 + random.nextInt(w.delay + 1);
            return true;
        }
        return tick < nextPut;
    }

    private boolean hole() {
        List<Cell> all = new ArrayList<>();
        for (int off = 0; off <= 2; off++) for (int s = -1; s <= 1; s += 2) for (int column = 0; column < Frame.WIDE; column++) all.add(w.frame.before(column, -1, s * off));
        return put(all, Kind.GROUND);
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

    private Danger.Seen seen() {
        double creeper = Double.POSITIVE_INFINITY, archer = creeper, other = creeper, wither = creeper;
        for (Mob m : mobs) {
            double d = Math.hypot(Math.hypot(m.x - w.x, m.z - w.z), m.y - w.y);
            int reach = m.who == Who.GHAST ? rules.ghast : rules.blaze;
            if (m.who == Who.WITHER && (d < Danger.WITHER || visible(m))) wither = Math.min(wither, d);
            if (m.who == Who.ENDERMAN || !visible(m)) continue;
            // Danger knows one limit for everything that shoots, so what is too far for ours counts as being at it.
            if (flies(m)) archer = Math.min(archer, reach > 20 ? d < reach ? 0 : 99 : d);
            else if (d <= SEES && m.who == Who.CREEPER) creeper = Math.min(creeper, d);
            else if (d <= SEES) other = Math.min(other, d);
        }
        return new Danger.Seen(creeper, archer, other, wither, false, false, 0, 6000, false, false);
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
        sinceHurt = 1000;
        popped = false;
        now = new Told();
        now.health = known = health;
        now.extra = extra;
        for (Mob m : mobs) {
            m.after = false;
            m.charge = m.step = 0;
        }
    }

    // ---- the server ----

    private void server() {
        if (tick >= putAt) {
            putAt = Integer.MAX_VALUE;
            if (!w.real(puts).full() && !Reach.overlaps(puts, w.x, w.y, w.z)) {
                w.set(puts, putKind);
                blocks++;
            }
        }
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
        if (wither > 0 && wither-- % witherEvery == 0) hurt(1, 1, "wither");
        for (Mob m : new ArrayList<>(mobs)) act(m);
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
                        balls.getLast().from = m;
                    }
                } else if (m.charge > 0) m.charge--;
            }
            case BLAZE -> {
                if (m.rest-- > 0 || !sees || d >= 48) return;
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
            case WITHER_SKELETON -> { if (walk(m, d, 0.138, 12)) wither(200, 40); }
            case WITHER -> {
                double flat = Math.max(0.1, Math.hypot(dx, dz));
                m.y += Math.clamp(w.y + 5 - m.y, -0.3, 0.3);
                if (flat > 3) {
                    m.x += dx / flat * 0.47;
                    m.z += dz / flat * 0.47;
                }
                // The middle head from 20 blocks, the two others from 30.
                if (m.step-- <= 0 && sees && d < 20) {
                    m.step = 40;
                    skull(m, 3);
                }
                if (m.charge-- <= 0 && sees && d < 30) {
                    m.charge = 20 + random.nextInt(10);
                    skull(m, 2.2);
                }
            }
            case CREEPER -> {
                if (m.charge > 0 || d < 3) m.charge = Math.max(0, m.charge + (d > 7 || !sees ? -1 : 1));
                else walk(m, d, 0.138, 0);
                if (m.charge < 30) return;
                explode(m.x, m.y, m.z, 3, "creeper");
                mobs.remove(m);
            }
        }
    }

    private void wither(int ticks, int every) {
        wither = ticks;
        witherEvery = every;
    }

    private void skull(Mob m, double up) {
        shoot(m.x, m.y + up, m.z, w.x - m.x, w.y + 0.9 - m.y - up, w.z - m.z, false);
        balls.getLast().skull = true;
    }

    private boolean walk(Mob m, double d, double speed, double damage) {
        m.rest--;
        if (d > 1.6) {
            m.x += (w.x - m.x) / d * Math.min(speed, d - 1);
            m.z += (w.z - m.z) / d * Math.min(speed, d - 1);
        }
        if (d > 2 || damage == 0 || m.rest > 0) return false;
        m.rest = 20;
        hurt(damage, 0, m.who.name().toLowerCase(Locale.ROOT));
        push((w.x - m.x) / Math.max(d, 0.1) * 0.28, 0.28, (w.z - m.z) / Math.max(d, 0.1) * 0.28);
        return true;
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
        b.early = random.nextInt(2 * w.delay + 1) - w.delay;
        balls.add(b);
    }

    private void fly(Ball b) {
        double v = Math.sqrt(b.vx * b.vx + b.vy * b.vy + b.vz * b.vz), f = (v + 0.1) * 0.95 / v;
        b.vx *= f;
        b.vy *= f;
        b.vz *= f;
        double away = Math.sqrt(sq(b.x - w.x) + sq(b.y - w.eye()) + sq(b.z - w.z)) - 0.5;
        // It hits when the middle of its reach is expected, and the way there takes a bit longer or shorter than thought.
        if (tactic.reach > 0 && !b.small && !b.skull && !b.tried && leavesAt < 0 && away - b.early * v * f <= tactic.reach / 2 + v / 2) {
            b.tried = true;
            if (away <= tactic.reach && away > 0) {
                back++;
                balls.remove(b);
                // It flies to where the ghast was seen, which has moved on by then.
                double moved = 0.12 * Math.sqrt(sq(b.from.x - w.x) + sq(b.from.z - w.z)) / 1.5;
                if (moved < 2 + 2 * random.nextDouble() && visible(b.from) && mobs.remove(b.from)) killed++;
                return;
            }
        }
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
                hurt(b.skull ? 12 : 9, 0, b.skull ? "skull" : "ghast");
                if (b.skull && health > 1) wither(800, 20);
                push(b.vx * 0.15, 0.28, b.vz * 0.15);
            }
            explode(b.x - b.vx / 20, b.y - b.vy / 20, b.z - b.vz / 20, 1, b.skull ? "skull" : "ghast");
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
        boolean broken = false;
        Cell c = Cell.at(x, y, z);
        List<Cell> open = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) for (int dz = -r; dz <= r; dz++) {
            Cell o = c.add(dx, dy, dz);
            Kind k = w.real(o);
            if (Math.sqrt(sq(o.middleX() - x) + sq(o.y() + 0.5 - y) + sq(o.middleZ() - z)) > power * 1.2 || k == Kind.OBSIDIAN) continue;
            if (k == Kind.PORTAL) broken = true;
            if (k == Kind.PORTAL) for (int[] i : Frame.INSIDE) if (w.real(w.frame.cell(i)) == Kind.PORTAL) w.set(w.frame.cell(i), Kind.AIR);
            if (k != Kind.AIR) w.set(o, Kind.AIR);
            open.add(o);
        }
        if (broken) putOut++;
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
        long ticks;
        int back, killed, runs, deaths, through, gone, fell, pops, twice;
        long firstDeath = -1;
        final java.util.Map<String, Integer> killers = new java.util.TreeMap<>(), why = new java.util.TreeMap<>();

        @Override public String toString() {
            return String.format(Locale.ROOT, "%d runs: %d dead (first seed %d) %s, %d through, %d left for good, %d fell, %d totems, %d runs with 2 or more; %s", runs, deaths, firstDeath, killers, through, gone, fell, pops, twice, why);
        }
    }

    static Sum many(Fight f, int runs) { return many(f, seed -> new Ambush(seed, f), runs); }

    static Sum many(Fight f, Rules rules, int runs) { return many(f, rules, Tactic.NONE, runs); }

    static Sum many(Fight f, Rules rules, Tactic tactic, int runs) { return many(f, seed -> new Ambush(seed, f, rules, tactic), runs); }

    private static Sum many(Fight f, java.util.function.LongFunction<Ambush> make, int runs) {
        Sum s = new Sum();
        for (long seed = 0; seed < runs; seed++) {
            Ambush a = make.apply(seed).run();
            s.ticks += a.tick;
            s.back += a.back;
            s.killed += a.killed;
            s.runs++;
            s.pops += a.pops;
            if (a.pops > 1) s.twice++;
            if (a.dead) {
                s.deaths++;
                if (s.firstDeath < 0) s.firstDeath = seed;
                s.killers.merge(a.killer, 1, Integer::sum);
            } else if (a.through) s.through++;
            else if (a.fell) s.fell++;
            else {
                s.gone++;
                s.why.merge(a.why.replaceAll("\\d+", "N"), 1, Integer::sum);
            }
        }
        return s;
    }

    /** @param a runs, who or all, how many of them, totems, lag */
    public static void main(String[] a) {
        int runs = Integer.parseInt(a[0]), many = Integer.parseInt(a[2]), totems = Integer.parseInt(a[3]), lag = Integer.parseInt(a[4]);
        for (Who who : Who.values()) if (a[1].equals("all") || who.name().equals(a[1])) for (Gear gear : new Gear[]{Gear.NETHERITE, Gear.PLAIN}) for (var rules : Rules.ALL.entrySet())
            System.out.println(many + " " + who + (gear == Gear.PLAIN ? " plain " : " prot4 ") + totems + " totems lag " + lag + ", " + rules.getKey() + ": " + many(new Fight(who, many, gear, totems, lag), rules.getValue(), runs));
    }

    /** What is best against ghasts. @param a runs, totems, lag */
    static final class Ghasts {
        public static void main(String[] a) {
            int runs = Integer.parseInt(a[0]), totems = Integer.parseInt(a[1]), lag = Integer.parseInt(a[2]);
            var all = new java.util.LinkedHashMap<String, Tactic>();
            all.put("as now", Tactic.NONE);
            all.put("pace 3", new Tactic(3, false, false, 0));
            all.put("pace 1", new Tactic(1, false, false, 0));
            all.put("repair", new Tactic(6, false, true, 0));
            all.put("close", new Tactic(6, true, false, 0));
            all.put("close, repair", new Tactic(6, true, true, 0));
            all.put("close, repair, pace 3", new Tactic(3, true, true, 0));
            all.put("hit back, 3 blocks", new Tactic(6, false, false, 3));
            all.put("hit back, 6 blocks", new Tactic(6, false, false, 6));
            all.put("close, repair, hit back 3", new Tactic(6, true, true, 3));
            for (int many = 0; many <= 2; many++) for (Gear gear : new Gear[]{Gear.NETHERITE, Gear.PLAIN}) for (var t : all.entrySet()) {
                Sum s = many(new Fight(Who.GHAST, many, gear, totems, lag), Rules.ALWAYS, t.getValue(), runs);
                System.out.printf(Locale.ROOT, "%d ghasts, %s, %-26s %3d%% through, %d dead, %d totems, %.0f s, %d hit back, %d ghasts killed; %s%n", many, gear == Gear.PLAIN ? "plain" : "prot4", t.getKey() + ":", 100 * s.through / s.runs, s.deaths, s.pops, s.ticks / 20.0 / s.runs, s.back, s.killed, s.why);
            }
        }
    }
}
