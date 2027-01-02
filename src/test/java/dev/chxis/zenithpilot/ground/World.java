package dev.chxis.zenithpilot.ground;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * A server with one account on foot, and what that account knows about it. Answers come late, some clicks are refused, and
 * whatever the real server or an anti-cheat wouldn't allow makes the test fail.
 */
final class World implements Game {
    private static final class Wrong extends RuntimeException {
        Wrong(String text) { super(text); }
    }

    final Random random;
    /** What the server has, and what the account sees. */
    final Map<Cell, Kind> real = new HashMap<>(), seen = new HashMap<>();
    /** Put or dug by us, not answered yet: what we take it for, and the number of the click. */
    private final Map<Cell, Kind> guess = new HashMap<>();
    private final Map<Cell, Integer> guessed = new HashMap<>();
    final Map<Stuff, Integer> bag = new EnumMap<>(Map.of(Stuff.HARD, 64));
    private final ArrayDeque<Runnable> toServer = new ArrayDeque<>(), toClient = new ArrayDeque<>();
    private final ArrayDeque<Integer> toServerAt = new ArrayDeque<>(), toClientAt = new ArrayDeque<>();
    private final Blocks base;
    int delay, tick, clicks, refused;
    double refuse, silent;
    /** Where someone stands. */
    java.util.function.Predicate<Cell> taken = c -> false;
    @Override public boolean taken(Cell c) { return taken.test(c); }
    /** The server doesn't take a block there, and nobody can see why. */
    java.util.function.Predicate<Cell> kelp = c -> false;
    /** Pitch below which an enderman is, for a while. */
    float eyes = -99;
    @Override public boolean stares(float yaw, float pitch) { return tick < 250 && pitch < eyes; }
    /** Ticks from one block of a portal to the next, or 0 for the way with corners and steps, and whether an anti-cheat takes no blocks in the air. */
    int quick, inAir;
    boolean noAir;
    /** Others change blocks here too, so a click may meet something else than what it was meant for. */
    boolean disturbed, skips;
    private int silence;
    double x, y, z, vx, vy, vz, fell, worstFall;
    float yaw, pitch;
    boolean onGround = true, sneak;
    private int sequence, answered;
    private Stuff hand;
    private Cell digging;
    private int digTicks;

    // ---- ender chests ----

    /** Where one was ever put or stood. What is there now is in the other maps. */
    final java.util.Set<Cell> chests = new java.util.HashSet<>(), foreign = new java.util.HashSet<>();
    /** Obsidian that lies around: x, y, z, how many, and the tick from which on it can be picked up. */
    final java.util.List<double[]> lying = new java.util.ArrayList<>();
    /** How far it rolls, how much still fits into the bag, and whether the server takes none, or opens one for every click. */
    double roll;
    int room = 640, mined;
    boolean noChests, opens, window;

    @Override public boolean enderChest(Cell c) { return at(c) == Kind.PART && chests.contains(c); }
    @Override public int fits() { return room; }
    @Override public java.util.List<double[]> obsidian() { return lying; }
    @Override public boolean window() { return window; }
    @Override public void closeWindow() { window = false; }

    private void drops(Cell c) {
        mined++;
        double a = random.nextDouble() * 2 * Math.PI;
        double ix = c.middleX() + Math.cos(a) * (0.25 + roll), iz = c.middleZ() + Math.sin(a) * (0.25 + roll);
        Cell to = Cell.at(ix, c.y(), iz);
        if (!real(to).free()) to = c;
        while (real(to.up(-1)).free() && to.y() > c.y() - 60) to = to.up(-1);
        if (real(to) != Kind.LAVA && real(to.up(-1)) != Kind.LAVA) lying.add(new double[]{to.equals(c) ? c.middleX() : ix, to.y(), to.equals(c) ? c.middleZ() : iz, 8, tick + 10});
    }

    /** As the game does it: everything within a block of whoever stands there. */
    private void picksUp() {
        for (var i = lying.iterator(); i.hasNext(); ) {
            double[] d = i.next();
            if (d[4] > tick || Math.abs(d[0] - x) > 1.42 || Math.abs(d[2] - z) > 1.42 || d[1] > y + 2.3 || d[1] + 0.25 < y - 0.5 || room < d[3]) continue;
            bag.merge(Stuff.OBSIDIAN, (int) d[3], Integer::sum);
            room -= (int) d[3];
            i.remove();
        }
    }

    private record Saved(Map<Cell, Kind> real, Map<Stuff, Integer> bag, double x, double y, double z) { }
    private Saved saved;

    World(Blocks base, Random random) {
        this.base = base;
        this.random = random;
        bag.put(Stuff.OBSIDIAN, 30);
        bag.put(Stuff.FILLER, 32);
        bag.put(Stuff.LIGHTER, 1);
        bag.put(Stuff.PICKAXE, 1);
        bag.put(Stuff.SWORD, 1);
        bag.put(Stuff.CHEST, 0);
        bag.put(Stuff.PLAIN_PICKAXE, 0);
    }

    void stand(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
        vx = vy = vz = 0;
    }

    Kind real(Cell c) { return real.getOrDefault(c, base.at(c)); }

    // ---- the account's side ----

    @Override public Kind at(int x, int y, int z) {
        Cell c = new Cell(x, y, z);
        Kind k = guess.get(c);
        if (k == null) k = seen.get(c);
        return k != null ? k : base.at(x, y, z);
    }
    @Override public int top(int x, int z) { return base.top(x, z); }
    @Override public double x() { return x; }
    @Override public double y() { return y; }
    @Override public double z() { return z; }
    @Override public double vx() { return vx; }
    @Override public double vz() { return vz; }
    @Override public float yaw() { return yaw; }
    @Override public float pitch() { return pitch; }
    @Override public double eye() { return y + (sneak ? 1.27 : 1.62); }
    @Override public boolean onGround() { return onGround; }
    @Override public int has(Stuff what) { return bag.get(what) + (what == Stuff.FILLER ? spare() : 0); }

    /** Obsidian that is left over when this portal and those after it are done. */
    private int spare() { return Math.max(0, bag.get(Stuff.OBSIDIAN) - (frame == null ? Frame.PIECES : Frame.PIECES - frame.done(this)) - later * Frame.PIECES); }
    int later;
    @Override public double[] middle(Cell c) {
        if (at(c) != Kind.PLANT) return new double[]{c.middleX(), c.y() + 0.5, c.middleZ()};
        // As flat as snow, or a flower beside the middle.
        int kind = Math.floorMod(c.x() * 31 + c.z() * 17, 9);
        return kind == 0 ? new double[]{c.middleX(), c.y() + 0.06, c.middleZ()} : new double[]{c.middleX() + (kind % 3 - 1) * 0.25, c.y() + 0.2, c.middleZ() + (kind / 3 - 1) * 0.25};
    }
    @Override public int sequence() { return sequence; }
    @Override public boolean answered(int sequence) { return answered >= sequence; }

    @Override public boolean hold(Stuff what) {
        if (what == Stuff.FILLER && bag.get(what) == 0 && spare() > 0) what = Stuff.OBSIDIAN;
        if (what == null || hand == what) return true;
        if (random.nextInt(3) == 0) hand = what;
        return false;
    }

    @Override public void click(Reach.Spot spot, Cell put, Kind as) {
        int n = ++sequence;
        clicks++;
        if (window) throw new Wrong("clicks with a chest open");
        if (put != null) guess(put, hand == Stuff.OBSIDIAN ? Kind.OBSIDIAN : as, n);
        if (hand == Stuff.CHEST) chests.add(put);
        double px = x, py = y, pz = z, ey = eye();
        float a = yaw, p = pitch;
        Stuff with = hand;
        send(() -> clicked(spot, put, with, n, px, py, pz, ey, a, p));
    }

    /** What a hit does when it gets to the server. */
    java.util.function.IntConsumer struck = id -> { };

    @Override public void hit(int id) {
        if (hand != Stuff.SWORD) throw new Wrong("hits with " + hand);
        send(() -> struck.accept(id));
    }

    private void guess(Cell c, Kind k, int n) {
        guess.put(c, k);
        guessed.put(c, n);
    }

    private void send(Runnable r) {
        toServer.add(r);
        toServerAt.add(tick + 1 + random.nextInt(delay + 1));
    }

    private void answer(Runnable r) {
        toClient.add(r);
        toClientAt.add(tick + 1 + random.nextInt(delay + 1));
    }

    // ---- the server's side ----

    private static Blocks through(Blocks b) { return through(b, true); }

    /** Everybody clicks through lava and water, and whoever stands in a portal through that. */
    private static Blocks through(Blocks b, boolean portal) {
        return new Blocks() {
            @Override public Kind at(int x, int y, int z) { return portal && b.at(x, y, z) == Kind.PORTAL || b.at(x, y, z) == Kind.LAVA || b.at(x, y, z) == Kind.WATER ? Kind.AIR : b.at(x, y, z); }
            @Override public int top(int x, int z) { return b.top(x, z); }
        };
    }

    private void clicked(Reach.Spot spot, Cell put, Stuff with, int n, double px, double py, double pz, double ey, float a, float p) {
        Blocks world = new Blocks() {
            @Override public Kind at(int x, int y, int z) { return real(new Cell(x, y, z)); }
            @Override public int top(int x, int z) { return base.top(x, z); }
        };
        if (put == null && with == Stuff.HARD) {
            // In the air. The clicked block is the empty cell itself.
            Cell c = spot.on();
            if (real(c) == Kind.AIR && !Reach.overlaps(c, px, py, pz)) {
                bag.merge(with, -1, Integer::sum);
                set(c, Kind.OBSIDIAN);
            }
            reply(n);
            return;
        }
        if (real(spot.on()) == Kind.PART || opens && with == Stuff.CHEST) {
            if (!opens) throw new Wrong("opens " + spot);
            answer(() -> window = true);
            reply(n);
            return;
        }
        var hit = Reach.looking(through(world, real(Cell.at(px, py + 0.01, pz)) == Kind.PORTAL), px, ey, pz, a, p);
        boolean refuses = random.nextDouble() < refuse;
        // The world may have changed under us only when an earlier click was refused.
        boolean fits = hit != null && hit.on().equals(spot.on()) && hit.side() == spot.side();
        if (disturbed && put != null && (real(put) != Kind.AIR && real(put) != Kind.PLANT || Reach.overlaps(put, px, py, pz))) fits = false;
        // On an empty place it ends up in that place itself. So does what was meant to go beside a block that never came.
        boolean air = put != null && (real(spot.on()).free() || sea && real(spot.on()) == Kind.WATER);
        if (air && !put.equals(spot.on()) && refused == 0 && !disturbed) throw new Wrong("clicked on nothing: " + spot);
        if (air) {
            double[] to = {spot.x() - px, spot.y() - ey, spot.z() - pz};
            double off = Math.abs(Math.toDegrees(-Math.atan2(to[1], Math.hypot(to[0], to[2]))) - p) + Math.abs(Math.IEEEremainder(Math.toDegrees(Math.atan2(-to[0], to[2])) - a, 360));
            if (off > 0.7 && refused == 0) throw new Wrong("looks past " + spot + " by " + off);
            var first = Reach.ray(through(world), px, ey, pz, to[0], to[1], to[2]);
            if (first != null && refused == 0 && Reach.distance(first, px, ey, pz) < Reach.distance(spot, px, ey, pz)) throw new Wrong("something is before " + spot);
            boolean seen = spot.side() == Side.SOUTH && pz > spot.on().z() + 1 || spot.side() == Side.NORTH && pz < spot.on().z() || spot.side() == Side.EAST && px > spot.on().x() + 1 || spot.side() == Side.WEST && px < spot.on().x();
            if (!seen && put.equals(spot.on()) && refused == 0) throw new Wrong("clicks the far side of " + spot);
            inAir++;
            if (noAir) refuses = true;
            put = spot.on();
            fits = true;
        }
        if (put != null && (taken.test(put) || kelp.test(put)) || noChests && with == Stuff.CHEST) refuses = true;
        if (!fits && refused == 0 && !disturbed) throw new Wrong("clicked " + spot + " but looks at " + hit);
        if (Reach.distance(spot, px, ey, pz) > 4.5) throw new Wrong("too far: " + spot);
        if (refuses) refused++;
        if (fits && !refuses) {
            if (put == null) {
                if (with != Stuff.LIGHTER) throw new Wrong("lights with " + with);
                light(spot.on().to(spot.side()));
            } else {
                if (with != Stuff.OBSIDIAN && with != Stuff.FILLER && with != Stuff.HARD && with != Stuff.CHEST) throw new Wrong("puts " + with);
                if (!air && !put.equals(spot.on().to(spot.side()))) throw new Wrong("would end up elsewhere: " + put);
                if (real(put) != Kind.AIR && real(put) != Kind.PLANT && real(put) != Kind.LAVA && real(put) != Kind.WATER) throw new Wrong("not free: " + put);
                if (Reach.overlaps(put, px, py, pz)) throw new Wrong("in its own way: " + put + " from " + px + " " + py + " " + pz);
                bag.merge(with, -1, Integer::sum);
                set(put, with == Stuff.CHEST ? Kind.PART : with != Stuff.FILLER ? Kind.OBSIDIAN : Kind.BLOCK);
            }
        }
        reply(n);
    }

    private final Map<Cell, Integer> fallsAt = new HashMap<>();
    int dug;

    /** Whatever is beside a hole comes in, and what lies loose above it falls. */
    private void opened(Cell c) {
        dug++;
        for (Side s : Side.values()) {
            Kind k = real(c.to(s));
            if (s != Side.DOWN && (k == Kind.LAVA || k == Kind.WATER && !sea)) throw new Wrong("lets in " + k + " at " + c);
        }
        if (DigUp.loose(real(c.up(1)))) fallsAt.put(c.up(1), tick + 2);
    }

    private void falling() {
        for (var e : new HashMap<>(fallsAt).entrySet()) {
            if (e.getValue() > tick) continue;
            fallsAt.remove(e.getKey());
            Cell from = e.getKey(), to = from;
            Kind k = real(from);
            if (!DigUp.loose(k)) continue;
            while (real(to.up(-1)).free() || sea && real(to.up(-1)) == Kind.WATER) to = to.up(-1);
            if (to.equals(from)) continue;
            set(from, Kind.AIR);
            if (DigUp.loose(real(from.up(1)))) fallsAt.put(from.up(1), tick + 2);
            Cell lands = to;
            int n = tick + 4 + 2 * (from.y() - to.y());
            landsAt.put(lands, n);
            lands(k, lands);
        }
        for (var e : new HashMap<>(landing).entrySet()) {
            if (landsAt.get(e.getKey()) > tick) continue;
            Cell c = e.getKey();
            while (!real(c).free() && real(c) != Kind.WATER) c = c.up(1);
            if (Reach.overlaps(c, x, y, z)) throw new Wrong("something falls on it at " + c);
            set(c, e.getValue());
            landing.remove(e.getKey());
        }
    }
    private final Map<Cell, Integer> landsAt = new HashMap<>();
    private final Map<Cell, Kind> landing = new HashMap<>();
    private void lands(Kind k, Cell c) { landing.put(c, k); }

    void set(Cell c, Kind k) {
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

    Frame frame;

    private void light(Cell fire) {
        boolean ok = frame.complete(new Blocks() {
            @Override public Kind at(int x, int y, int z) { return real(new Cell(x, y, z)); }
            @Override public int top(int x, int z) { return 0; }
        });
        for (int[] i : Frame.INSIDE) ok &= real(frame.cell(i)) == Kind.AIR;
        if (!ok && disturbed) return;
        if (!ok) throw new Wrong("lit too early");
        for (int[] i : Frame.INSIDE) set(frame.cell(i), Kind.PORTAL);
    }

    // ---- each tick ----

    void run(Act act) {
        tick++;
        if (silence > 0) silence--;
        else if (random.nextDouble() < silent) silence = random.nextInt(20, 120);
        if (act.dig() != null) dig(act.dig());
        else digging = null;
        yaw += (float) Math.IEEEremainder(act.yaw() - yaw, 360); // so it can be more than a full turn
        pitch = act.pitch();
        sneak = act.sneak();
        jump = act.jump();
        unheard &= jump;
        move(act);
        while (silence == 0 && !toServer.isEmpty() && toServerAt.peek() <= tick) {
            toServerAt.remove();
            toServer.remove().run();
        }
        if (falls) falling();
        picksUp();
        if (sea && tick % 5 == 0) flows();
        if (sea) {
            breath = Math.min(300, breath + (at(Cell.at(x, eye(), z)) == Kind.WATER ? -1 : 4));
            least = Math.min(least, breath);
            if (breath < 0) throw new Wrong("drowns at " + x + " " + y + " " + z);
        }
        while (!toClient.isEmpty() && toClientAt.peek() <= tick) {
            toClientAt.remove();
            toClient.remove().run();
        }
    }

    /** Whether water may come in, and then it flows and can be swum in. */
    boolean sea;
    int breath = 300, least = 300;
    /** After a login the server doesn't hear of a key that was pressed before it and still is. */
    private boolean jump, unheard;
    private final java.util.Set<Cell> flowing = new java.util.HashSet<>();

    /** Down from any water, and to the sides where it can't go down, seven blocks far. */
    private void flows() {
        Map<Cell, Integer> level = new HashMap<>();
        for (boolean more = true; more; ) {
            more = false;
            for (Cell c : real.keySet()) {
                Kind k = real(c);
                if (k != Kind.AIR && !flowing.contains(c) || k.full()) continue;
                int best = wet(c.up(1), level) > 0 ? 8 : 0;
                for (Side s : Side.FLAT) if (real(c.to(s).up(-1)).full() || !flowing.contains(c.to(s)) && base.at(c.to(s)) == Kind.WATER) best = Math.max(best, wet(c.to(s), level) - 1);
                if (best > level.getOrDefault(c, 0)) {
                    level.put(c, best);
                    more = true;
                }
            }
        }
        for (Cell c : java.util.List.copyOf(real.keySet())) {
            boolean now = level.getOrDefault(c, 0) > 0;
            if (now && flowing.add(c)) set(c, Kind.WATER);
            if (!now && flowing.remove(c) && real(c) == Kind.WATER) set(c, Kind.AIR);
        }
    }
    private int wet(Cell c, Map<Cell, Integer> level) { return real(c) != Kind.WATER ? 0 : base.at(c) == Kind.WATER ? 9 : level.getOrDefault(c, 0); }

    private void swim(Act a) {
        double r = Math.toRadians(a.yaw()), push = !a.forward() ? 0 : a.sneak() && onGround ? 0.006 : 0.02;
        // What runs in from the side takes it along, harder than it can walk against while sneaking.
        Cell in = Cell.at(x, y + 0.01, z);
        if (at(in.up(1)) != Kind.WATER) for (Side s : Side.FLAT) if (at(in.to(s)) == Kind.WATER && at(in.to(s).up(1)) == Kind.WATER) {
            vx -= s.x * 0.014;
            vz -= s.z * 0.014;
        }
        vx -= Math.sin(r) * push;
        vz += Math.cos(r) * push;
        boolean up = a.jump() && !unheard;
        vy += up ? 0.04 : a.sneak() ? -0.04 : 0;
        boolean hits = false;
        onGround = false;
        for (int i = 0; i < 8; i++) {
            if (free(x, y + vy / 8, z)) y += vy / 8;
            else {
                onGround = vy < 0;
                if (onGround) y = Math.floor(y + 1e-6);
                vy = 0;
            }
            if (free(x + vx / 8, y, z)) x += vx / 8; else { vx = 0; hits = true; }
            if (free(x, y, z + vz / 8)) z += vz / 8; else { vz = 0; hits = true; }
        }
        vx *= 0.8;
        vz *= 0.8;
        vy = vy * 0.8 - 0.005;
        fell = 0;
        // Out over an edge.
        if (hits && free(x - Math.sin(r) * 0.1, y + vy + 0.6, z + Math.cos(r) * 0.1)) vy = 0.3;
    }

    /** Whether digging lets things fall and flow. */
    boolean falls;

    boolean alive() { return silence == 0; }

    private void dig(Cell c) {
        var hit = Reach.looking(through(this), x, eye(), z, yaw, pitch);
        if (hit == null || !hit.on().equals(c)) throw new Wrong("digs " + c + " but looks at " + hit);
        // As flat as snow.
        double[] m = middle(c);
        double off = Math.toDegrees(-Math.atan2(m[1] - eye(), Math.hypot(m[0] - x, m[2] - z))) - pitch;
        if ((at(c) == Kind.PLANT || at(c) == Kind.SCRAP) && Math.abs(off) > 1) throw new Wrong("looks over " + c + " by " + off);
        if (!c.equals(digging)) digTicks = 0;
        digging = c;
        // The server hears of the start, too, and answers that.
        if (digTicks == 0 && at(c) != Kind.AIR) {
            int start = ++sequence;
            send(() -> reply(start));
        }
        boolean chest = at(c) == Kind.PART;
        if (chest && (!chests.contains(c) || foreign.contains(c))) throw new Wrong("digs something that isn't its own at " + c);
        if (chest && hand != Stuff.PLAIN_PICKAXE) throw new Wrong("mines an ender chest with " + hand);
        if (chest && Math.abs(off) > 1) throw new Wrong("looks past the middle of the chest by " + off);
        if (at(c) == Kind.AIR || ++digTicks < (at(c) == Kind.OBSIDIAN ? 190 : chest ? 75 : 8)) return;
        // A step made of it goes again, but never a part of the frame.
        if (at(c) == Kind.OBSIDIAN) for (int[] o : Frame.OBSIDIAN) if (frame != null && frame.cell(o).equals(c)) throw new Wrong("breaks the frame");
        int n = ++sequence;
        guess(c, Kind.AIR, n);
        // A number that the server never hears of.
        if (skips && random.nextInt(8) == 0) sequence++;
        digTicks = 0;
        send(() -> {
            if (random.nextDouble() < refuse) refused++;
            else {
                Kind was = real(c);
                if (chest && was == Kind.PART) drops(c);
                set(c, Kind.AIR);
                if (falls) opened(c);
                // Leaves drop nothing, and what falls isn't for building.
                if (falls && was == Kind.GROUND && random.nextInt(10) > 0) bag.merge(Stuff.FILLER, 1, Integer::sum);
            }
            reply(n);
        });
    }

    /** How high it is, from the bottom of its place. */
    private double high(Cell c) {
        Kind k = at(c);
        return k == Kind.LOW ? 0.875 : k.full() || k == Kind.PART || k == Kind.SCRAP ? 1 : 0;
    }

    private boolean free(double x, double y, double z) {
        for (int cx = (int) Math.floor(x - 0.3); cx <= (int) Math.ceil(x + 0.3) - 1; cx++) for (int cz = (int) Math.floor(z - 0.3); cz <= (int) Math.ceil(z + 0.3) - 1; cz++)
            for (int cy = (int) Math.floor(y); cy <= (int) Math.ceil(y + 1.8) - 1; cy++) {
                double h = high(new Cell(cx, cy, cz));
                if (h > 0 && y < cy + h) return false;
            }
        return true;
    }

    /** Up onto something a little higher without a jump. */
    private boolean step(double nx, double nz) {
        if (!onGround) return false;
        for (double up = 0.125; up <= 0.6; up += 0.125) if (free(x, y + up, z) && free(nx, y + up, nz)) {
            y += up;
            return true;
        }
        return false;
    }

    /** Close to the game's own movement, in small steps so that nothing is passed through. */
    private void move(Act a) {
        if (sea && (at(Cell.at(x, y + 0.01, z)) == Kind.WATER || at(Cell.at(x, y + 0.4, z)) == Kind.WATER)) {
            swim(a);
            return;
        }
        if (a.jump() && onGround) vy = 0.42;
        boolean ice = onGround && at(Cell.at(x, y - 0.5, z)) == Kind.ICE;
        double push = (ice ? 0.023 : onGround ? 0.1 : 0.02) * 0.98 * (a.forward() ? a.sneak() ? 0.3 : 1 : 0), r = Math.toRadians(a.yaw());
        vx -= Math.sin(r) * push;
        vz += Math.cos(r) * push;
        if (a.sneak() && onGround && vy <= 0) {
            while (vx != 0 && free(x + vx, y - 0.6, z)) vx = Math.abs(vx) < 0.05 ? 0 : vx - Math.signum(vx) * 0.05;
            while (vz != 0 && free(x, y - 0.6, z + vz)) vz = Math.abs(vz) < 0.05 ? 0 : vz - Math.signum(vz) * 0.05;
        }
        boolean was = onGround;
        double dy = vy;
        onGround = false;
        for (int i = 0; i < 8; i++) {
            if (free(x, y + dy / 8, z)) y += dy / 8;
            else {
                if (dy < 0) {
                    double down = Math.floor(y + 1e-6), low = Math.floor(y + 1e-6 - 0.875) + 0.875;
                    y = low > down && !free(x, low - 0.01, z) ? low : down;
                    onGround = true;
                }
                vy = 0;
                break;
            }
        }
        if (onGround) {
            worstFall = Math.max(worstFall, fell);
            fell = 0;
        } else fell = Math.max(0, fell - dy);
        for (int i = 0; i < 8; i++) {
            if (free(x + vx / 8, y, z) || step(x + vx / 8, z)) x += vx / 8; else vx = 0;
            if (free(x, y, z + vz / 8) || step(x, z + vz / 8)) z += vz / 8; else vz = 0;
        }
        vy = (vy - 0.08) * 0.98;
        double drag = ice ? 0.892 : was ? 0.546 : 0.91;
        vx *= drag;
        vz *= drag;
    }

    // ---- disconnects ----

    void save() { saved = new Saved(new HashMap<>(real), new EnumMap<>(bag), x, y, z); }

    /** The connection is gone and comes back. What was on its way to the server may or may not get there. */
    void cut(boolean rollback) {
        // Everything up to some point does, and nothing after it.
        for (int n = random.nextInt(toServer.size() + 1); n > 0; n--) toServer.remove().run();
        toServer.clear();
        toServerAt.clear();
        toClient.clear();
        toClientAt.clear();
        if (rollback && saved != null) {
            real.clear();
            real.putAll(saved.real);
            bag.putAll(saved.bag);
            stand(saved.x, saved.y, saved.z);
        }
        guess.clear();
        guessed.clear();
        seen.clear();
        seen.putAll(real);
        sequence = answered = 0;
        unheard = jump;
        refused = 0;
        hand = null;
        silence = 0;
        vx = vy = vz = 0;
        fell = 0;
        onGround = true; // Zenith thinks so after joining
        // The server moves whoever is inside a block out of it, upwards.
        while (!free(x, y, z)) y = Math.floor(y) + 1;
    }

    int count(Kind k) { return (int) real.values().stream().filter(v -> v == k).count(); }
}
