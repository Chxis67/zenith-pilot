package dev.chxis.zenithpilot.ground;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * A server and one account that glides, stands and builds high up, with a line between them that takes its time. Everything
 * the server hears or says comes in order, and it only deals with it in its own ticks. It judges by what it knows.
 */
final class SkySim implements Sky {
    private static final int TICK = 50;
    private record Packet(long at, Runnable does) { }
    record Body(double x, double y, double z, double tall) { }

    final Random random;
    final Blocks base;
    /** What the server has, and what the account sees. */
    final Map<Cell, Kind> real = new HashMap<>(), seen = new HashMap<>();
    private final Map<Cell, Kind> guess = new HashMap<>();
    private final Map<Cell, Integer> guessed = new HashMap<>();
    final Map<Stuff, Integer> bag = new EnumMap<>(Stuff.class);
    private final ArrayDeque<Packet> up = new ArrayDeque<>(), down = new ArrayDeque<>();

    /** Milliseconds each way, and up to this much more for each packet. */
    int msUp, msDown, jitter;
    /** Chance that a block in the air is refused, and one that is put against another. */
    double refuseAir, refuse;
    /** The server refuses blocks in the air that come sooner than this after the one before, and all of the first ones. */
    int gap, firstRefused;
    /** Chance that a click in the air is dropped without a word, and one against a block. */
    double drops, dropsOthers;
    /** Chance per tick that another ghast comes, 24 to 128 blocks away. */
    double ghasts;
    /** Chance per tick that the server ends the glide, moves the account back, pushes it, or says nothing for a while. */
    double endsGlide, movesBack, pushes, silent;
    /** The elytra doesn't open any more. */
    boolean broken;
    void breaks() {
        broken = true;
        gliding = sglide = false;
    }

    int tick, later;
    /** A click that was on its way when something pushed it can't fit any more. */
    int pushedUntil;
    Frame frame;

    // the account
    final Glide g = new Glide();
    boolean onGround, sneak, gliding = true;
    private boolean moving;
    private int sequence, sinceStart = 100, digTicks;
    int answered;
    Stuff hand;
    private Cell digging;

    // the server
    private long now, nextServerTick, silentUntil, lastAir = Long.MIN_VALUE / 2;
    private double sx, sy, sz, fell;
    private float syaw, spitch;
    private boolean ssneak, sglide = true, sground, back;
    int airClicks, airTaken, airRefused, clicks, refusals, cuts;
    /** What must not happen: standing on nothing, a block in its own way, a click that doesn't fit, and moving into a block. */
    int stoodOnNothing, ownWay, wrongClicks, bumps, pushed, movedBack;
    String wrong = "";
    double damage, worstDamage;
    boolean lava;

    private record Saved(Map<Cell, Kind> real, Map<Stuff, Integer> bag, double x, double y, double z) { }
    private Saved saved;

    SkySim(Blocks base, Random random) {
        this.base = base;
        this.random = random;
        bag.put(Stuff.OBSIDIAN, 64);
        bag.put(Stuff.FILLER, 0);
        bag.put(Stuff.LIGHTER, 1);
        bag.put(Stuff.PICKAXE, 1);
        nextServerTick = random.nextInt(TICK);
    }

    void start(double x, double y, double z, double vx, double vy, double vz, float pitch) {
        g.x = sx = x;
        g.y = sy = y;
        g.z = sz = z;
        g.vx = vx;
        g.vy = vy;
        g.vz = vz;
        g.yaw = syaw = (float) Math.toDegrees(Math.atan2(-vx, vz));
        g.pitch = spitch = pitch;
    }

    Kind real(Cell c) { return real.getOrDefault(c, base.at(c)); }
    final Blocks truth = new Blocks() {
        @Override public Kind at(int x, int y, int z) { return real(new Cell(x, y, z)); }
        @Override public int top(int x, int z) { return base.top(x, z); }
    };
    double fallen() { return fell; }

    // ---- what the account knows ----

    /** Nothing gets up there. */
    @Override public void hit(int id) { }
    @Override public Kind at(int x, int y, int z) {
        if (seen.isEmpty() && guess.isEmpty()) return base.at(x, y, z);
        Cell c = new Cell(x, y, z);
        Kind k = guess.get(c);
        if (k == null) k = seen.get(c);
        return k != null ? k : base.at(x, y, z);
    }
    @Override public int top(int x, int z) { return base.top(x, z); }
    @Override public double x() { return g.x; }
    @Override public double y() { return g.y; }
    @Override public double z() { return g.z; }
    @Override public double vx() { return g.vx; }
    @Override public double vy() { return g.vy; }
    @Override public double vz() { return g.vz; }
    @Override public float yaw() { return g.yaw; }
    @Override public float pitch() { return g.pitch; }
    private static double eyes(boolean glides, boolean sneaks) { return glides ? 0.4 : sneaks ? 1.27 : 1.62; }
    @Override public double eye() { return g.y + eyes(gliding, sneak); }
    @Override public boolean onGround() { return onGround; }
    @Override public boolean gliding() { return gliding; }
    /** What the tab list says, which is about right. */
    @Override public int answerTicks() { return (msUp + msDown) / TICK + 1; }
    @Override public int sequence() { return sequence; }
    @Override public boolean answered(int n) { return answered >= n; }
    @Override public int has(Stuff what) { return bag.getOrDefault(what, 0) + (what == Stuff.FILLER || what == Stuff.HARD ? spare() : 0); }
    private int spare() { return Math.max(0, bag.get(Stuff.OBSIDIAN) - (frame == null ? Frame.PIECES : Frame.PIECES - frame.done(this)) - later * Frame.PIECES); }

    @Override public boolean hold(Stuff what) {
        if (what == Stuff.HARD) what = Stuff.OBSIDIAN;
        if (what == Stuff.FILLER && bag.get(what) == 0 && spare() > 0) what = Stuff.OBSIDIAN;
        if (what == null || hand == what) return true;
        if (!moving && random.nextInt(3) == 0 && bag.get(what) > 0) hand = what;
        return false;
    }

    // ---- the line ----

    private void send(Runnable r) { up.add(new Packet(Math.max(up.isEmpty() ? 0 : up.peekLast().at, now + msUp + random.nextInt(jitter + 1)), r)); }
    private void answer(Runnable r) { down.add(new Packet(Math.max(down.isEmpty() ? 0 : down.peekLast().at, now + msDown + random.nextInt(jitter + 1)), r)); }

    boolean alive() { return now >= silentUntil; }

    @Override public void click(Reach.Spot spot, Cell put, Kind as) {
        int n = ++sequence;
        Stuff with = hand;
        if (put != null) {
            guess.put(put, with == Stuff.OBSIDIAN ? Kind.OBSIDIAN : as);
            guessed.put(put, n);
        }
        // Against nothing it is a block in the air, trusted or not.
        boolean air = at0(spot.on()) == Kind.AIR && (put == null || put.equals(spot.on())) && (with == Stuff.OBSIDIAN || with == Stuff.FILLER);
        if (air) send(() -> inAir(spot, with, n, put != null));
        else {
            clicks++;
            send(() -> clicked(spot, put, with, n));
        }
    }
    private Kind at0(Cell c) { return seen.getOrDefault(c, base.at(c)); }

    // ---- the server ----

    private Body body() { return new Body(sx, sy, sz, sglide ? 0.6 : ssneak ? 1.5 : 1.8); }

    /** Whether a player fits there between the blocks as they really are. */
    boolean room(double x, double y, double z) {
        Body b = new Body(x, y + 1e-4, z, 1.8 - 2e-4);
        for (int cx = (int) Math.floor(x - 0.3); cx <= Math.floor(x + 0.3); cx++) for (int cz = (int) Math.floor(z - 0.3); cz <= Math.floor(z + 0.3); cz++)
            for (int cy = (int) Math.floor(y); cy <= Math.floor(y + 1.8); cy++) if (solid(real(new Cell(cx, cy, cz))) && touches(b, new Cell(cx, cy, cz))) return false;
        return true;
    }

    private static boolean touches(Body b, Cell c) {
        return b.x + 0.3 > c.x() && b.x - 0.3 < c.x() + 1 && b.z + 0.3 > c.z() && b.z - 0.3 < c.z() + 1 && b.y + b.tall > c.y() + 1e-7 && b.y < c.y() + 1 - 1e-7;
    }

    private void inAir(Reach.Spot spot, Stuff with, int n, boolean last) {
        airClicks++;
        if (random.nextDouble() < drops) {
            airRefused++;
            return;
        }
        Cell c = spot.on();
        double away = Math.sqrt(Math.pow(spot.x() - sx, 2) + Math.pow(spot.y() - sy - eyes(sglide, ssneak), 2) + Math.pow(spot.z() - sz, 2));
        if (away > 4.5) bad("too far for a click in the air: " + away);
        if (touches(body(), c)) {
            ownWay++;
            bad("in its own way in the air: " + c + " " + body());
        }
        boolean no = back || airClicks <= firstRefused || now - lastAir < (long) gap * TICK || random.nextDouble() < refuseAir || real(c) != Kind.AIR || touches(body(), c);
        lastAir = now;
        look = c;
        double eye = sy + eyes(sglide, ssneak);
        if (switch (spot.side()) {
            case UP -> eye <= c.y() + 1;
            case WEST -> sx >= c.x();
            case EAST -> sx <= c.x() + 1;
            case NORTH -> sz >= c.z();
            case SOUTH -> sz <= c.z() + 1;
            default -> eye >= c.y();
        }) unseen++;
        no |= unseen > unseenMost;
        if (no) {
            airRefused++;
            answer(() -> seen.put(c, real(c)));
        } else {
            airTaken++;
            bag.merge(with, -1, Integer::sum);
            set(c, with == Stuff.OBSIDIAN ? Kind.OBSIDIAN : Kind.BLOCK);
        }
        reply(n);
    }

    private void bad(String text) {
        wrongClicks++;
        if (wrong.isEmpty()) wrong = text;
    }

    private void clicked(Reach.Spot spot, Cell put, Stuff with, int n) {
        var hit = Reach.looking(truth, sx, sy + eyes(sglide, ssneak), sz, syaw, spitch);
        if (random.nextDouble() < dropsOthers) {
            refusals++;
            return;
        }
        boolean no = back || random.nextDouble() < refuse, fits = hit != null && hit.on().equals(spot.on()) && hit.side() == spot.side();
        if (no) refusals++;
        // The world may have changed under it only when something went wrong before.
        if (!fits && tick > pushedUntil && refusals + airRefused + cuts + pushed + movedBack == 0) bad("clicked " + spot + " but looks at " + hit);
        if (fits && !no) {
            if (put == null) {
                if (with != Stuff.LIGHTER) bad("lights with " + with);
                light();
            } else if (real(put) == Kind.AIR && !touches(body(), put)) {
                if (!put.equals(spot.on().to(spot.side()))) bad("would end up elsewhere: " + put);
                bag.merge(with, -1, Integer::sum);
                set(put, with == Stuff.OBSIDIAN ? Kind.OBSIDIAN : Kind.BLOCK);
            } else if (refusals + airRefused + cuts + pushed + movedBack == 0) bad("not free: " + put);
        }
        reply(n);
    }

    private void set(Cell c, Kind k) {
        real.put(c, k);
        answer(() -> seen.put(c, k));
    }

    private void reply(int n) {
        answer(() -> {
            answered = Math.max(answered, n);
            guessed.entrySet().removeIf(e -> {
                if (e.getValue() > n) return false;
                guess.remove(e.getKey());
                return true;
            });
        });
    }

    private void light() {
        boolean ok = frame.complete(truth);
        for (int[] i : Frame.INSIDE) ok &= real(frame.cell(i)) == Kind.AIR;
        if (!ok) bad("lit too early");
        else for (int[] i : Frame.INSIDE) set(frame.cell(i), Kind.PORTAL);
    }

    private static boolean solid(Kind k) { return k.full() || k == Kind.PART || k == Kind.HARM; }

    private boolean under(double x, double y, double z) {
        for (int i = 0; i < 4; i++) if (solid(real(Cell.at(x + (i < 2 ? -0.3 : 0.3), y - 0.01, z + (i % 2 == 0 ? -0.3 : 0.3))))) return true;
        return false;
    }

    /** Clicks at a side nobody can see from there, and ones without looking there in that tick or right before. An anti-cheat counts them, and refuses when it has seen too many. */
    int unseen, unlooked, unseenMost = Integer.MAX_VALUE;
    private Cell look;

    private static boolean looksAt(Cell c, double x, double y, double z, float yaw, float pitch) {
        double a = Math.toRadians(yaw), p = Math.toRadians(pitch), dx = -Math.sin(a) * Math.cos(p), dy = -Math.sin(p), dz = Math.cos(a) * Math.cos(p);
        for (double d = 0; d < 5; d += 0.02) if (Cell.at(x + dx * d, y + dy * d, z + dz * d).equals(c)) return true;
        return false;
    }

    private void moved(double x, double y, double z, float yaw, float pitch, boolean ground) {
        if (look != null && !looksAt(look, x, y + eyes(sglide, ssneak), z, yaw, pitch) && !looksAt(look, sx, sy + eyes(sglide, ssneak), sz, syaw, spitch)) unlooked++;
        look = null;
        if (back) return;
        double tall = sglide ? 0.6 : ssneak ? 1.5 : 1.8;
        for (int cx = (int) Math.floor(x - 0.3); cx <= (int) Math.floor(x + 0.3); cx++) for (int cz = (int) Math.floor(z - 0.3); cz <= (int) Math.floor(z + 0.3); cz++)
            for (int cy = (int) Math.floor(y); cy <= (int) Math.floor(y + tall); cy++) {
                Cell c = new Cell(cx, cy, cz);
                if (solid(real(c)) && touches(new Body(x, y + 1e-4, z, tall - 2e-4), c) && !touches(new Body(sx, sy + 1e-4, sz, tall - 2e-4), c)) {
                    bumps++;
                    setBack();
                    return;
                }
            }
        fell = sglide && sy - y < 0.5 ? Math.min(fell, 1) : Math.max(0, fell + sy - y);
        sx = x;
        sy = y;
        sz = z;
        syaw = yaw;
        spitch = pitch;
        sground = ground;
        if (real(Cell.at(x, y, z)) == Kind.LAVA) lava = true;
        if (!ground) return;
        if (!under(x, y, z)) stoodOnNothing++;
        double hurts = Math.max(0, Math.ceil(fell - 3));
        damage += hurts;
        worstDamage = Math.max(worstDamage, hurts);
        fell = 0;
        sglide = false;
    }

    private void setBack() {
        back = true;
        double x = sx, y = sy, z = sz;
        answer(() -> {
            g.x = x;
            g.y = y;
            g.z = z;
            g.vx = g.vy = g.vz = 0;
            onGround = false;
            send(() -> back = false);
        });
    }

    // ---- ghasts and fire, as in the game: they look for someone who is about as high as they are, and shoot every three seconds ----

    static final class Ghast {
        double x, y, z, vx, vy, vz;
        int charge;
        boolean angry;
    }
    private record Ball(double x, double y, double z, double fromX, double fromZ, int hits) { }
    final java.util.List<Ghast> around = new java.util.ArrayList<>();
    private final java.util.List<Ball> balls = new java.util.ArrayList<>();
    private final Map<Cell, Integer> burns = new HashMap<>();
    private int serverTicks;
    int shots, hits, broken2, ghastsCame;
    /** Hearts times two. It gets one back every four seconds, and good armour takes three quarters of all damage. */
    double health = 20, lowestHealth = 20;
    int lastHurt = -1000;
    private static final double ARMOUR = 0.25, RANGE = 64;

    boolean sees(double x, double y, double z) {
        double up = eyes(gliding, sneak), dx = x - g.x, dy = y - g.y - up, dz = z - g.z;
        int n = (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz));
        for (int i = 0; i < 2 * n; i++) if (real(Cell.at(g.x + dx * i / 2 / n, g.y + up + dy * i / 2 / n, g.z + dz * i / 2 / n)).full()) return false;
        return true;
    }

    private static double away(Ghast q, double x, double y, double z) { return Math.sqrt((q.x - x) * (q.x - x) + (q.y - y) * (q.y - y) + (q.z - z) * (q.z - z)); }
    /** Whether a ghast in sight is nearer than this. */
    boolean ghast(double blocks) { return around.stream().anyMatch(q -> away(q, g.x, g.y, g.z) < blocks && sees(q.x, q.y + 2, q.z)); }

    private void hurt(double raw) {
        if (raw > 0) lastHurt = tick;
        health -= raw * ARMOUR;
        lowestHealth = Math.min(lowestHealth, health);
        if (health <= 0) damage = 20;
    }

    private void ghasts() {
        if (++serverTicks % 80 == 0) health = Math.min(20, health + 1);
        if (random.nextDouble() < ghasts) for (int i = 0; i < 20; i++) {
            Ghast q = new Ghast();
            double a = random.nextDouble(6.283), far = random.nextDouble(24, 110);
            q.x = sx + Math.cos(a) * far;
            q.z = sz + Math.sin(a) * far;
            q.y = random.nextDouble(35, 118);
            if (base.at(Cell.at(q.x, q.y, q.z)) != Kind.AIR || base.at(Cell.at(q.x, q.y + 4, q.z)) != Kind.AIR) continue;
            ghastsCame++;
            around.add(q);
            break;
        }
        // Whoever is too far off or has been there long enough is gone again.
        around.removeIf(q -> away(q, sx, sy, sz) > 128 || random.nextInt(1600) == 0);
        for (Ghast q : around) {
            if (random.nextInt(60) == 0) {
                q.vx = random.nextDouble(-0.2, 0.2);
                q.vy = random.nextDouble(-0.15, 0.15);
                q.vz = random.nextDouble(-0.2, 0.2);
            }
            if (base.at(Cell.at(q.x + q.vx * 10, q.y + q.vy * 10 + 2, q.z + q.vz * 10)) == Kind.AIR && q.y + q.vy < 118) {
                q.x += q.vx;
                q.y += q.vy;
                q.z += q.vz;
            }
            boolean sees = away(q, sx, sy, sz) < RANGE && sees(q.x, q.y + 2, q.z);
            if (!q.angry && sees && Math.abs(q.y - sy) <= 4 && random.nextInt(10) == 0) q.angry = true;
            if (!q.angry || !sees) {
                q.charge = Math.max(0, q.charge - 1);
                continue;
            }
            if (++q.charge < 20) continue;
            q.charge = -40;
            shots++;
            balls.add(new Ball(sx, sy + 0.9, sz, q.x, q.z, serverTicks + 10 + (int) (away(q, sx, sy, sz) / 1.6)));
        }
        for (var i = balls.iterator(); i.hasNext(); ) {
            Ball b = i.next();
            if (b.hits > serverTicks) continue;
            i.remove();
            explode(b);
        }
        burns.entrySet().removeIf(e -> {
            if (e.getValue() > serverTicks) return false;
            if (real(e.getKey()) == Kind.FIRE) set(e.getKey(), Kind.AIR);
            return true;
        });
        if (serverTicks % 10 == 0 && real(Cell.at(sx, sy + 0.01, sz)) == Kind.FIRE) hurt(2);
    }

    private void explode(Ball b) {
        boolean direct = Math.hypot(Math.hypot(sx - b.x, sz - b.z), sy + 0.9 - b.y) < 1.3, touches = direct;
        Cell at = Cell.at(b.x, b.y, b.z);
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) touches |= real.getOrDefault(at.add(dx, dy, dz), Kind.AIR) != Kind.AIR;
        if (!touches) return;
        hits++;
        boolean portal = false;
        for (int dx = -2; dx <= 2; dx++) for (int dy = -2; dy <= 2; dy++) for (int dz = -2; dz <= 2; dz++) {
            Cell c = at.add(dx, dy, dz);
            if (Math.sqrt(dx * dx + dy * dy + dz * dz) > 1.8) continue;
            Kind k = real.getOrDefault(c, Kind.AIR);
            portal |= k == Kind.PORTAL;
            if (k == Kind.BLOCK && random.nextDouble() < 0.6) {
                broken2++;
                set(c, Kind.AIR);
            }
        }
        if (portal) for (int[] i : Frame.INSIDE) if (real(frame.cell(i)) == Kind.PORTAL) set(frame.cell(i), Kind.AIR);
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            Cell c = at.add(dx, dy, dz);
            Kind below = real.getOrDefault(c.up(-1), Kind.AIR);
            if (real(c) != Kind.AIR || !below.full() || random.nextInt(3) != 0) continue;
            set(c, Kind.FIRE);
            // Netherrack burns on and on.
            burns.put(c, below == Kind.BLOCK ? Integer.MAX_VALUE : serverTicks + random.nextInt(60, 300));
        }
        double far = Math.hypot(Math.hypot(sx - b.x, sz - b.z), sy - b.y) / 2, impact = 1 - Math.min(1, far);
        // The second of two at once only counts for what it does more.
        hurt(Math.max(direct ? 9 : 0, impact <= 0 ? 0 : 1.5 * ((impact * impact + impact) * 7 + 1)));
        if (impact <= 0) return;
        double ox = sx - b.fromX, oz = sz - b.fromZ, d = Math.max(0.1, Math.hypot(ox, oz)), s = impact * 0.8;
        pushed++;
        answer(() -> {
            g.vx += ox / d * s;
            g.vz += oz / d * s;
            g.vy = Math.max(g.vy, 0.3);
            onGround = false;
        });
    }

    private void serverTick() {
        while (!up.isEmpty() && up.peek().at <= now) up.remove().does.run();
        if (ghasts > 0) ghasts();
        if (sglide && random.nextDouble() < endsGlide) {
            sglide = false;
            answer(() -> gliding = false);
        }
        if (random.nextDouble() < movesBack && !back) {
            movedBack++;
            setBack();
        }
        if (random.nextDouble() < pushes) {
            pushed++;
            double a = random.nextDouble(6.283), s = random.nextDouble(0.2, 0.9);
            answer(() -> {
                g.vx += Math.cos(a) * s;
                g.vz += Math.sin(a) * s;
                g.vy = Math.max(g.vy, 0.36);
                onGround = false;
            });
        }
    }

    // ---- each tick of the account ----

    /** One tick in the air, with the elytra started again when the server says that it is over. */
    void run(Lander.Look look) {
        sinceStart++;
        if (!gliding && !onGround && sinceStart >= 5) {
            sinceStart = 0;
            gliding = !broken; // with a broken one nothing starts at all
            send(() -> {
                if (!sground && !broken) sglide = true;
                else answer(() -> gliding = false);
            });
        }
        moving = false;
        input(look.yaw(), look.pitch(), false);
        if (gliding) glide();
        else walk(new Act(look.yaw(), look.pitch(), false, false, false, null));
        end();
    }

    void run(Act a) {
        sinceStart++;
        if (a.dig() != null) dig(a.dig());
        else digging = null;
        moving = a.forward() || a.jump() || a.sneak();
        input(a.yaw(), a.pitch(), a.sneak());
        if (gliding && !onGround) glide();
        else walk(a);
        end();
    }

    private void input(float yaw, float pitch, boolean sneaks) {
        g.yaw += (float) Math.IEEEremainder(yaw - g.yaw, 360);
        g.pitch = pitch;
        if (sneaks != sneak) send(() -> ssneak = sneaks);
        sneak = sneaks;
    }

    private void end() {
        double x = g.x, y = g.y, z = g.z;
        float yaw = g.yaw, pitch = g.pitch;
        boolean ground = onGround;
        send(() -> moved(x, y, z, yaw, pitch, ground));
        pass();
    }

    /** Time goes by, here and on the server. */
    void pass() {
        tick++;
        if (alive() && random.nextDouble() < silent) silentUntil = now + random.nextInt(1000, 6000);
        long end = now + TICK;
        while (nextServerTick < end) {
            now = nextServerTick;
            if (alive()) serverTick();
            nextServerTick += TICK;
        }
        now = end;
        while (!down.isEmpty() && down.peek().at <= now) down.remove().does.run();
    }

    private void dig(Cell c) {
        var hit = Reach.looking(this, g.x, eye(), g.z, g.yaw, g.pitch);
        if (hit == null || !hit.on().equals(c)) bad("digs " + c + " but looks at " + hit);
        if (!c.equals(digging)) digTicks = 0;
        digging = c;
        // With Efficiency V, which is what someone who carries obsidian has.
        if (at(c) == Kind.AIR || ++digTicks < (at(c) == Kind.OBSIDIAN ? 45 : 8)) return;
        if (frame != null) for (int[] o : Frame.OBSIDIAN) if (frame.cell(o).equals(c)) bad("breaks the frame");
        int n = ++sequence;
        guess.put(c, Kind.AIR);
        guessed.put(c, n);
        digTicks = 0;
        send(() -> {
            if (random.nextDouble() < refuse) refusals++;
            else set(c, Kind.AIR);
            reply(n);
        });
    }

    private boolean free(double x, double y, double z, double tall) {
        for (int cx = (int) Math.floor(x - 0.3); cx <= (int) Math.ceil(x + 0.3) - 1; cx++) for (int cz = (int) Math.floor(z - 0.3); cz <= (int) Math.ceil(z + 0.3) - 1; cz++)
            for (int cy = (int) Math.floor(y); cy <= (int) Math.ceil(y + tall) - 1; cy++) if (solid(at(cx, cy, cz))) return false;
        return true;
    }

    private void glide() {
        Glide next = g.copy();
        next.tick(true);
        g.vx = next.vx;
        g.vy = next.vy;
        g.vz = next.vz;
        onGround = false;
        step(next.vx, next.vy, next.vz, 0.6);
        if (onGround) gliding = false;
    }

    private void step(double dx, double dy, double dz, double tall) {
        int n = 8 + (int) (8 * Math.abs(dy));
        for (int i = 0; i < n; i++) {
            if (free(g.x, g.y + dy / n, g.z, tall)) g.y += dy / n;
            else {
                if (dy < 0) {
                    g.y = Math.round(g.y + dy / n + 0.4999); // on top of what is there
                    onGround = true;
                }
                g.vy = 0;
                break;
            }
        }
        for (int i = 0; i < n; i++) {
            if (free(g.x + dx / n, g.y, g.z, tall)) g.x += dx / n; else g.vx = 0;
            if (free(g.x, g.y, g.z + dz / n, tall)) g.z += dz / n; else g.vz = 0;
        }
    }

    /** Close to the game's own movement on foot, in small steps so that nothing is passed through. */
    private void walk(Act a) {
        double tall = a.sneak() ? 1.5 : 1.8;
        if (a.jump() && onGround) g.vy = 0.42;
        double push = (onGround ? 0.1 : 0.02) * 0.98 * (a.forward() ? a.sneak() ? 0.3 : 1 : 0), r = Math.toRadians(a.yaw());
        g.vx -= Math.sin(r) * push;
        g.vz += Math.cos(r) * push;
        if (a.sneak() && onGround && g.vy <= 0) {
            while (g.vx != 0 && free(g.x + g.vx, g.y - 0.6, g.z, tall)) g.vx = Math.abs(g.vx) < 0.05 ? 0 : g.vx - Math.signum(g.vx) * 0.05;
            while (g.vz != 0 && free(g.x, g.y - 0.6, g.z + g.vz, tall)) g.vz = Math.abs(g.vz) < 0.05 ? 0 : g.vz - Math.signum(g.vz) * 0.05;
            while (g.vx != 0 && g.vz != 0 && free(g.x + g.vx, g.y - 0.6, g.z + g.vz, tall)) {
                g.vx = Math.abs(g.vx) < 0.05 ? 0 : g.vx - Math.signum(g.vx) * 0.05;
                g.vz = Math.abs(g.vz) < 0.05 ? 0 : g.vz - Math.signum(g.vz) * 0.05;
            }
        }
        boolean was = onGround;
        onGround = false;
        step(g.vx, g.vy, g.vz, tall);
        g.vy = (g.vy - 0.08) * 0.98;
        double drag = was ? 0.546 : 0.91;
        g.vx *= drag;
        g.vz *= drag;
    }

    /** Someone else has flown it to another place. */
    void elsewhere(double x, double y, double z, double vx, double vy, double vz) {
        while (!up.isEmpty()) up.remove().does.run();
        while (!down.isEmpty()) down.remove().does.run();
        back = false;
        balls.clear();
        gliding = sglide = !broken;
        onGround = sground = false;
        fell = 0;
        start(x, y, z, vx, vy, vz, 0);
    }

    // ---- disconnects ----

    void save() { saved = new Saved(new HashMap<>(real), new EnumMap<>(bag), sx, sy, sz); }

    /** The connection is gone and comes back. What was on its way to the server may or may not get there. @param crash only the blocks go back in time */
    void cut(boolean rollback, boolean crash) {
        cuts++;
        while (!up.isEmpty()) {
            var p = up.remove();
            if (random.nextBoolean()) p.does.run();
        }
        down.clear();
        if (rollback && saved != null) {
            real.clear();
            real.putAll(saved.real);
            if (!crash) {
                bag.putAll(saved.bag);
                sx = saved.x;
                sy = saved.y;
                sz = saved.z;
            }
        }
        around.clear();
        balls.clear();
        health = Math.max(health, 16); // it eats before it goes on
        back = false;
        guess.clear();
        guessed.clear();
        seen.clear();
        seen.putAll(real);
        sequence = answered = 0;
        hand = null;
        g.x = sx;
        g.y = sy;
        g.z = sz;
        g.vx = g.vy = g.vz = 0;
        gliding = sglide = sneak = ssneak = moving = false;
        fell = 0;
        sinceStart = 0;
        onGround = true; // Zenith says so always, and the plugin looks at the floor
    }

    int count(Kind k) { return (int) real.values().stream().filter(v -> v == k).count(); }
}
