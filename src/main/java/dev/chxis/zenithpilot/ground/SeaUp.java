package dev.chxis.zenithpilot.ground;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Out of a cave under the sea. Steps through the rock up to right below its floor, a hole there beside the last one, up through
 * the water, and onto a block that it puts at the surface. The last step is closed in, so the sea fills only the hole and there
 * is air where it stands. Until it is up it can go back down to where it came from, and it does when something is wrong.
 *
 * <p>Where it goes on after a disconnect is seen from the world, except for what it closed on its way.
 */
public final class SeaUp {
    public enum State { WORKING, DONE, FAILED }

    /**
     * @param breath ticks of air that are left
     * @param well   healthy enough for something that may cost health
     * @param foe    something that swims and hurts is near
     * @param flees  it was hurt badly in the water, so all that counts is the nearest air
     */
    public record Now(int breath, boolean day, boolean well, boolean foe, boolean flees, Hearts hearts) { }

    /** The extra hearts of an enchanted apple. While it HAS them it goes on past a drowned, and a little further than its breath lasts. CAN is before it has eaten one. */
    public enum Hearts { NONE, CAN, HAS }

    /**
     * The hole beside the last step, and the top of the water above it.
     * @param pit how far it goes down below that step. What lies loose on the floor of the sea falls in there instead of having to be dug under water
     */
    record Hole(Cell at, Side side, int top, int pit) { }

    /** Blocks of water. It rises about three in a second, and has breath for fifteen. */
    static final int DEEPEST = 32;
    /** Sand and gravel that lies on the floor and comes down first. */
    private static final int LOOSE = 5, PIT = 3, BY_HAND = 2;
    private static final int BREATH = 300, SPARE = 60, WAITS = 3600, FLOATS = 400, POURS = 200, STUCK = 40, NO_ANSWER = 40, LOGIN = 60, LONGEST_BACK = 3600, LONGEST_UP = 12_000, SIDE = 60, AGAIN = 2, FALLS = 25;
    /** Blocks in a tick, slower than it really is. */
    private static final double RISES = 0.13, SINKS = 0.1;
    private static final double BESIDE = 0.15;
    private static final int STEPS = 8000, SHORT_OF_BREATH = 120;
    /** Ticks for a drowned to go away before an apple is used. And without breath, which costs a heart each second. */
    private static final int PATIENT = 400, HOLDS_OUT = 80;

    private final Cell door;
    private final Predicate<Cell> room;
    private final int pace;
    private Builder stairs;
    private WayOut hands;
    private Cell step, column, pad, dug, hop;
    private Side side;
    private int pit;
    private final List<Cell> closed = new ArrayList<>();
    /** Closed steps that it has left for another one. They are on the way back down. */
    private final List<Cell> left = new ArrayList<>();
    private int waited, poured, rests, floated, turned, ticks, tries, again;
    private double highest = Double.NEGATIVE_INFINITY;
    private double from;
    private int since, number, unanswered, pressed;
    /** The server has answered what was put or dug last. */
    private boolean settled;
    /** Why it goes back, or null. */
    private String back;
    private State state = State.WORKING;
    private String why = "", doing = "";
    private boolean dark, opens;

    /**
     * @param door where it came from, beside the portal
     * @param room whether it can take off from there
     */
    public SeaUp(Cell door, Predicate<Cell> room, int pace) {
        this.door = door;
        // A hole in a step that it has left would close the way back down.
        this.room = c -> room.test(c) && left.stream().noneMatch(l -> l.x() == c.x() && l.z() == c.z());
        this.pace = pace;
        hands = new WayOut(pace);
    }

    public State state() { return state; }
    public String why() { return why; }
    public String doing() { return doing; }
    /** It is closed in below the sea and only needs daylight. There is no better place for waiting. */
    public boolean dark() { return dark; }
    /** Everything is ready, and next it opens the floor of the sea. The last moment for eating. */
    public boolean opens() { return opens; }
    /** Ticks since it began, or since the last login. */
    public int ticks() { return ticks; }
    public boolean calm() { return stairs == null || stairs.calm(); }
    /** Something else needed the hands. */
    public void again() { if (stairs != null) stairs.again(); }

    /** Whether it is in the water by itself, so that nothing else may stop it there. */
    public static boolean swims(Blocks b, Cell feet) { return b.at(feet.up(1)) == Kind.WATER || b.at(feet) == Kind.WATER && !b.at(feet.up(-1)).full(); }

    // ---- where ----

    /** What is dug beside a step so that it can swim up from there, or null when that isn't a good place for it. */
    static Hole hole(Blocks b, Cell c, Predicate<Cell> room) {
        Kind roof = b.at(c.up(2));
        if (!roof.firm() || DigUp.loose(roof) || !b.at(c.up(-1)).firm()) return null;
        for (Side s : Side.FLAT) {
            Cell in = c.to(s), last = in.up(2);
            if (!clear(b, in, s.opposite()) || !clear(b, in.up(1), s.opposite())) continue;
            int y = last.y(), loose = 0;
            if (!rock(b.at(last)) && !DigUp.loose(b.at(last))) continue;
            if (!DigUp.loose(b.at(last))) y++;
            while (DigUp.loose(b.at(in.x(), y, in.z())) && ++loose <= LOOSE) y++;
            int top = surface(b, in.x(), y, in.z()), pit = 0;
            while (pit < Math.min(PIT, loose) && clear(b, in.up(-pit - 1), null)) pit++;
            while (pit > 0 && !b.at(in.up(-pit - 1)).firm()) pit--;
            if (loose - pit > BY_HAND || !b.at(in.up(-pit - 1)).firm() || DigUp.loose(b.at(in.up(-pit - 1)))) continue;
            if (loose > LOOSE || top < 0 || top - y > DEEPEST || hot(b, in, last.y(), y) || !room.test(new Cell(in.x(), top, in.z()))) continue;
            return new Hole(in, s, top, pit);
        }
        return null;
    }

    /** Rock, or it has been dug already, and closed all around. Otherwise it is where the steps came from, or a cave, and the sea would run off there. */
    private static boolean clear(Blocks b, Cell c, Side open) {
        for (Side s : Side.FLAT) if (s != open && !b.at(c.to(s)).full()) return false;
        return (rock(b.at(c)) || b.at(c) == Kind.AIR) && !wet(b, c);
    }
    private static boolean rock(Kind k) { return k == Kind.GROUND || k == Kind.BLOCK; }

    private static boolean wet(Blocks b, Cell c) {
        for (Side s : Side.values()) if (WayOut.pool(b.at(c.to(s))) || b.at(c.to(s)) == Kind.UNKNOWN) return true;
        return false;
    }

    private static boolean hot(Blocks b, Cell c, int from, int to) {
        for (int y = from; y <= to; y++) for (Side s : Side.FLAT) {
            Kind k = b.at(c.x() + s.x, y, c.z() + s.z);
            if (k == Kind.LAVA || k == Kind.HARM || k == Kind.UNKNOWN) return true;
        }
        return false;
    }

    /** Y above the water that begins there, or -1000 when it isn't water up to the open air. */
    private static int surface(Blocks b, int x, int y, int z) {
        if (b.at(x, y, z) != Kind.WATER) return -1000;
        while (b.at(x, y, z) == Kind.WATER) y++;
        return b.at(x, y, z) == Kind.AIR && b.at(x, y + 1, z) == Kind.AIR && b.top(x, z) <= y ? y : -1000;
    }

    /** The lowest place of the floor of the sea there, or {@link Integer#MIN_VALUE}. */
    private static int floor(Blocks b, int x, int z) {
        int y = b.top(x, z);
        if (y == Integer.MIN_VALUE) return y;
        while (b.at(x, y - 1, z) == Kind.WATER || b.at(x, y - 1, z) == Kind.ICE) y--;
        return y - 4;
    }

    // ---- each tick ----

    public Act tick(Game g, boolean alive, Now now) {
        Act act = work(g, alive, now);
        if (!act.jump()) pressed = 0;
        else if (pressed++ == 0) from = g.y();
        if (pressed < 6) return act;
        // Zenith only tells the server about a key when that changes, also after a login. The server then holds it down in the
        // water, because it doesn't know that the key for up is pressed. So let go of it for a moment.
        pressed = 0;
        return g.y() > from + 0.1 ? act : new Act(act.yaw(), act.pitch(), act.forward(), false, act.sneak(), act.dig());
    }

    private Act work(Game g, boolean alive, Now now) {
        ticks++;
        // Not every number is answered: some it only counts up.
        unanswered = g.answered(g.sequence()) || g.sequence() != number ? 0 : unanswered + 1;
        number = g.sequence();
        settled = g.answered(number) || unanswered > NO_ANSWER;
        if (state != State.WORKING) return Act.still(g);
        Cell feet = Walk.at(g, g.x(), g.y(), g.z());
        // After a disconnect: with a roof over it, it isn't in the sea yet but in the step beside the hole, and the water has come in there.
        if (step == null && back == null && g.at(feet) == Kind.WATER && g.at(feet.up(2)).full() && g.at(feet.up(-1)).full() && poured(g, feet)) step = feet;
        // Its head can be in the water there too, until the hole is free.
        if (swims(g, feet) && !feet.equals(step)) return swim(g, feet, now);
        boolean stands = g.onGround() && Walk.stands(g) && g.at(feet) != Kind.WATER;
        if (stands && DigUp.sky(g, feet)) return ashore(g);
        if (back != null) return down(g, feet.equals(step) ? feet : Walk.feet(g));
        if (pad != null) return g.at(pad).firm() ? climb(g) : new Act(g.yaw(), 0, false, true, false, null);
        column = null;
        highest = Double.NEGATIVE_INFINITY;
        // Pushed away, or that is where it was before a disconnect.
        if (step != null && !feet.equals(step)) step = null;
        if (step == null && poured(g, feet)) step = feet;
        if (step != null) return open(g, feet, now);
        if (stairs == null && !g.onGround()) return Act.still(g);
        if (ticks > LONGEST_UP && calm()) {
            stairs = null;
            return giveUp(g, "the steps took too long");
        }
        doing = "Cutting steps up to the sea";
        if (stairs == null) stairs = new Builder(new DigUp(c -> hole(g, c, room) != null, (x, z) -> floor(g, x, z)), pace);
        Act act = stairs.tick(g, alive);
        if (stairs.state() == Builder.State.DONE) step = feet;
        if (stairs.state() == Builder.State.FAILED) back = stairs.why();
        if (stairs.state() != Builder.State.WORKING) stairs = null;
        return act;
    }

    /** The side on which the sea has come in already, up to the surface. */
    private boolean poured(Blocks b, Cell feet) {
        side = null;
        for (Side s : Side.FLAT) {
            Cell in = feet.to(s);
            if (b.at(in.up(1)) == Kind.WATER && b.at(in.up(2)) == Kind.WATER && surface(b, in.x(), in.y() + 1, in.z()) > 0) side = s;
        }
        return side != null;
    }

    private Act open(Game g, Cell feet, Now now) {
        boolean opened = opens;
        opens = false;
        if (side == null) {
            Hole h = hole(g, feet, room);
            if (h == null) return giveUp(g, "the floor of the sea isn't what it was");
            side = h.side;
            pit = h.pit;
        }
        Cell in = feet.to(side);
        boolean shut = g.at(in.up(2)).full(); // nothing has come in yet
        doing = "Below the floor of the sea";
        if (shut) {
            for (int up = 0; up < 2; up++) for (Side s : Side.FLAT) {
                Cell c = feet.to(s).up(up);
                if (s == side || g.at(c).full()) continue;
                if (!closed.contains(c)) closed.add(c);
                return hand(g, hands.close(g, c), "it couldn't close the last step");
            }
            dark = !now.day;
            if (dark) return Act.still(g);
            boolean foe = now.foe && !(now.hearts != Hearts.NONE && waited > PATIENT);
            if (!now.well || foe || now.breath < BREATH) {
                if (++waited > WAITS) return giveUp(g, now.foe ? "something dangerous swims there" : "it didn't get healthy enough for the way up");
                return Act.still(g);
            }
        }
        if (now.breath < SHORT_OF_BREATH) return giveUp(g, "it ran short of breath below the floor of the sea");
        boolean digs = shut || g.at(in).full() || g.at(in.up(1)).full();
        Act middle = digs ? middle(g, feet) : null;
        if (middle != null) return middle;
        for (int up = 1; up >= (shut ? -pit : 0); up--) if (g.at(in.up(up)).full()) {
            poured = rests = 0;
            return hand(g, hands.dig(g, in.up(up)), "it couldn't dig the hole");
        }
        if (shut && waits(in.up(2))) return Act.still(g);
        if (shut) {
            opens = true;
            if (!opened) return Act.still(g);
            return hand(g, hands.dig(g, in.up(2)), "it couldn't open the floor of the sea");
        }
        int top = surface(g, in.x(), in.y(), in.z());
        if (top < 0) return ++poured > POURS ? giveUp(g, "the sea didn't come in as it should") : Act.still(g);
        // What lay on the floor may still come down, and it would be in there with it.
        if (++rests < FALLS) return Act.still(g);
        // For the surface. While it swims nothing can be moved in the bag.
        if (!g.hold(Stuff.FILLER)) return Act.still(g);
        if (now.foe && now.hearts != Hearts.HAS) return giveUp(g, "something dangerous swims there");
        // With its own head in the water there is no air to wait for, so it goes while it has enough for the way up.
        boolean under = g.at(Cell.at(g.x(), g.eye(), g.z())) == Kind.WATER && (top - g.eye()) / RISES < now.breath - SPARE;
        if (now.breath < BREATH && !under || !now.well) return ++waited > WAITS ? giveUp(g, "it couldn't get its breath and its health back") : Act.still(g);
        if (++turned > STUCK * 4) return giveUp(g, "it couldn't get into the water");
        return toward(g, in, true);
    }

    /** Before it begins to dig there everything has to be answered. Then no more, because the beginning is such a click itself. */
    private boolean waits(Cell c) {
        if (!settled && !c.equals(dug)) return true;
        dug = c;
        return false;
    }

    private Act hand(Game g, Act act, String wrong) {
        if (hands.state() != WayOut.State.FAILED) return act;
        String text = hands.why();
        hands = new WayOut(pace);
        return ++tries < 3 ? Act.still(g) : giveUp(g, wrong + ", because " + text);
    }

    private Act giveUp(Game g, String text) {
        back = text;
        tries = 0;
        turned = 0;
        hands = new WayOut(pace);
        return Act.still(g);
    }

    private static Act middle(Game g, Cell feet) { return Walk.inMiddle(g, feet) ? null : Walk.to(g, feet, feet); }

    private static Act toward(Game g, Cell c, boolean jump) {
        double dx = c.middleX() - g.x(), dz = c.middleZ() - g.z();
        return new Act((float) Math.toDegrees(Math.atan2(-dx, dz)), 0, Math.hypot(dx, dz) > BESIDE, jump, false, null);
    }

    // ---- in the water ----

    private Act swim(Game g, Cell feet, Now now) {
        if (column == null) {
            column = feet;
            since = ticks + LOGIN; // right after a login it can't move yet
            floated = 0;
            if (step == null) below(g, feet);
        }
        Cell eyes = Cell.at(g.x(), g.eye(), g.z());
        int top = g.at(eyes) == Kind.WATER ? surface(g, eyes.x(), eyes.y(), eyes.z()) : eyes.y();
        if (g.at(eyes) != Kind.WATER) return surfaced(g, feet, now);
        if (back != null && !now.flees) return sink(g, feet, now);
        doing = "Swimming up through the sea";
        if (g.y() > highest + 0.3) {
            highest = g.y();
            since = Math.max(since, ticks);
        }
        double up = top < 0 ? Double.POSITIVE_INFINITY : top - g.eye(), low = step == null ? Double.POSITIVE_INFINITY : g.y() - step.y();
        boolean blocked = top < 0 || ticks - since > STUCK, strong = now.hearts == Hearts.HAS, foe = now.foe && !strong;
        boolean late = up / RISES > now.breath - SPARE / 3 + (strong ? HOLDS_OUT : 0);
        // It knows no way down, and the way up is closed.
        if (step == null && ticks - since > FLOATS) return failed(g, "it can't get up through the water");
        // Whatever is nearer has air.
        if (now.flees) return up / RISES <= low / SINKS ? toward(g, column, true) : sink(g, feet, now);
        if ((blocked || late || foe) && low / SINKS < (blocked ? now.breath : up / RISES)) {
            back = foe ? "something dangerous swims there" : blocked ? "something was in the way in the water" : "it was too deep for its breath";
            return sink(g, feet, now);
        }
        return toward(g, column, true);
    }

    /** The last step, for whoever comes back in the water above it: there is air beside the bottom of the hole. */
    private void below(Blocks b, Cell c) {
        for (; b.at(c) == Kind.WATER; c = c.up(-1)) for (Side s : Side.FLAT) {
            Cell to = c.to(s);
            if (b.at(to.up(1)) != Kind.AIR || !b.at(to.up(-1)).full() || !b.at(to.up(2)).full() || b.at(to).full()) continue;
            step = to;
            side = s.opposite();
            return;
        }
    }

    /** Back down to where there is air. */
    private Act sink(Game g, Cell feet, Now now) {
        doing = "Going back down through the sea";
        if (step == null) {
            // Without knowing where it came from there is only up.
            back = null;
            return toward(g, column, true);
        }
        Cell in = side == null ? column : step.to(side);
        if (feet.y() > step.y() || g.y() > step.y() + 0.4) return new Act(toward(g, in, false).yaw(), 0, toward(g, in, false).forward(), false, true, null);
        // It may have sunk past it, into the part of the hole for the gravel.
        return toward(g, step, g.y() < step.y() + 0.1);
    }

    private Act surfaced(Game g, Cell feet, Now now) {
        doing = "Putting a block at the surface";
        if (back != null) return now.breath < BREATH && floated++ < FLOATS ? toward(g, column, true) : sink(g, feet, now);
        if (++floated > (step == null ? 10 * FLOATS : FLOATS)) {
            String text = "it couldn't get out of the water at the surface";
            if (step == null) return failed(g, text);
            floated = 0;
            back = text;
            return toward(g, column, true);
        }
        if (pad != null && g.at(pad).firm() && settled) return climb(g);
        int y = surface(g, feet.x(), feet.y(), feet.z()) - 1;
        if (y < 0) return toward(g, column, true);
        // Where kelp or a boat is, the server doesn't take it. So every few seconds it tries another side.
        if (pad == null || pad.y() != y || floated % SIDE == 0) {
            pad = null;
            for (int i = 0; i < Side.FLAT.length && pad == null; i++) {
                Side s = Side.FLAT[(i + floated / SIDE) % Side.FLAT.length];
                Cell c = new Cell(column.x() + s.x, y, column.z() + s.z);
                if (!g.taken(c) && g.at(c) == Kind.WATER && g.at(c.up(1)) == Kind.AIR && g.at(c.up(2)) == Kind.AIR && g.at(c.up(3)) == Kind.AIR || g.at(c).firm()) pad = c;
            }
        }
        Act go = toward(g, column, true);
        if (pad == null || go.forward()) return go;
        Act put = hands.close(g, pad);
        if (hands.state() == WayOut.State.FAILED) hands = new WayOut(pace);
        return new Act(put.yaw(), put.pitch(), false, true, false, null);
    }

    private Act climb(Game g) {
        double dx = pad.middleX() - g.x(), dz = pad.middleZ() - g.z();
        return new Act((float) Math.toDegrees(Math.atan2(-dx, dz)), 0, true, g.y() < pad.y() + 1, false, null);
    }

    private Act ashore(Game g) {
        Cell feet = Walk.feet(g);
        Act middle = middle(g, feet);
        if (middle != null) return middle;
        if (Math.hypot(g.vx(), g.vz()) > 0.005) return Act.still(g);
        state = State.DONE;
        return Act.still(g);
    }

    // ---- back ----

    /** Down the steps to the portal. First the sea is shut out again. */
    private Act down(Game g, Cell feet) {
        doing = "Going back down, because " + back;
        // The cave can go up in between, and a jump that doesn't go on in the air lands where it began.
        if (!g.onGround()) return hop == null ? Act.still(g) : Walk.to(g, hop, feet);
        hop = null;
        if (++turned > LONGEST_BACK) return failed(g, back + ", and it couldn't get back down");
        if (feet.equals(step) && side != null) {
            Cell in = feet.to(side);
            // What runs in pushes it to the wall, harder than it can walk, until the sea is shut out.
            Act middle = g.at(feet) == Kind.WATER ? null : middle(g, feet);
            if (middle != null) return middle;
            if (!g.at(in.up(1)).full()) return backHand(g, hands.close(g, in.up(1)));
            if (g.at(feet) == Kind.WATER || g.at(in) == Kind.WATER) return Act.still(g); // it runs dry
            side = null;
            // Here it is safer than on the long way down. What swam there goes away, and somewhere beside this the water may be free.
            if (g.at(in.up(2)) == Kind.WATER && again++ < AGAIN) {
                left.add(feet);
                back = null;
                step = pad = null;
                tries = turned = waited = rests = 0;
                return Act.still(g);
            }
        }
        if (feet.equals(door)) return failed(g, back);
        // The server may put back what it has just dug, and then it would stand in that.
        Cell to = next(g, feet, door);
        if (to == null && closed.stream().noneMatch(c -> g.at(c).full() && beside(feet, c))) {
            left.remove(feet);
            if (!left.isEmpty()) to = next(g, feet, left.getLast());
            // After a disconnect it only sees that the steps go on behind there.
            if (to == null) for (Side s : Side.FLAT) {
                Cell c = feet.to(s);
                if (g.at(c).full() && behind(g, c, feet) && !wet(g, c) && !wet(g, c.up(1))) closed.addAll(List.of(c.up(1), c));
            }
        }
        if (to != null) {
            if (!settled) return Act.still(g);
            if (to.y() > feet.y()) hop = to;
            return Walk.to(g, to, feet);
        }
        for (Cell c : closed) if (g.at(c).full() && beside(feet, c)) {
            Act middle = middle(g, feet);
            return middle != null ? middle : waits(c) ? Act.still(g) : backHand(g, hands.dig(g, c));
        }
        return failed(g, back + ", and the way back down is gone");
    }

    /** Whether the steps go on there, straight on or round a corner. */
    private static boolean behind(Blocks b, Cell c, Cell from) {
        if (b.at(c.up(-1)).free()) return true;
        for (Side s : Side.FLAT) if (!c.to(s).equals(from) && b.at(c.to(s)).free()) return true;
        return false;
    }

    private static boolean beside(Cell feet, Cell c) { return Math.abs(c.x() - feet.x()) + Math.abs(c.z() - feet.z()) == 1 && (c.y() == feet.y() || c.y() == feet.y() + 1); }

    private Act backHand(Game g, Act act) {
        if (hands.state() != WayOut.State.FAILED) return act;
        String text = hands.why();
        hands = new WayOut(pace);
        return ++tries < 5 ? Act.still(g) : failed(g, back + ", and " + text);
    }

    private Act failed(Game g, String text) {
        state = State.FAILED;
        why = text;
        return Act.still(g);
    }

    /** The first step of the way there, however long. */
    private static Cell next(Blocks b, Cell from, Cell goal) {
        if (!Walk.standable(b, goal)) return null;
        Map<Cell, Cell> after = new HashMap<>();
        ArrayDeque<Cell> open = new ArrayDeque<>();
        after.put(goal, goal);
        open.add(goal);
        while (!open.isEmpty() && after.size() < STEPS) {
            Cell to = open.remove();
            for (Side s : Side.FLAT) for (int up = -1; up <= 1; up++) {
                Cell c = to.add(s.x, up, s.z);
                if (after.containsKey(c) || !Walk.standable(b, c) || up < 0 && !b.at(c.up(2)).free() || up > 0 && !b.at(to.up(2)).free()) continue;
                after.put(c, to);
                if (c.equals(from)) return to;
                open.add(c);
            }
        }
        return null;
    }
}
