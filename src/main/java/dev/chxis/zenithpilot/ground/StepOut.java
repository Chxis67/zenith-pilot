package dev.chxis.zenithpilot.ground;

/** Out of a portal to a place close by, and long enough outside for a portal to carry it again. */
public final class StepOut {
    /** Ten ticks outside are enough for the server. */
    private static final int OUTSIDE = 15;
    private static final int LONGEST = 400;

    private final Cell goal;
    /** The step it is taking. In a jump it goes on with that. */
    private Cell to, from;
    private int ticks, outside;
    private boolean failed;
    /** Whether it gives up when lava or fire comes to where it goes. */
    private final boolean dry;
    private static final int NEAR = 4;
    private int began;

    public StepOut(Cell goal) { this(goal, false); }
    public StepOut(Cell goal, boolean dry) {
        this.goal = goal;
        this.dry = dry;
    }

    public boolean done() { return outside >= OUTSIDE; }
    public boolean failed() { return failed; }

    public Act tick(Game g) {
        if (++ticks > LONGEST) failed = true;
        if (dry) {
            // From here to the take-off it takes about two seconds, and in the nether lava gets four blocks far in those.
            int near = Arrival.dry(g, goal);
            if (ticks == 1) began = near;
            if (near <= 1 || near < began && near <= NEAR || g.at(Walk.feet(g)) != Kind.PORTAL && Arrival.dry(g, Walk.feet(g)) <= 1) failed = true;
        }
        Cell feet = Walk.feet(g);
        if (failed) return Act.still(g);
        if (!g.onGround()) return to == null ? Act.still(g) : Walk.to(g, to, from);
        if (feet.equals(goal) && Walk.inMiddle(g, feet)) {
            outside++;
            return Act.still(g);
        }
        outside = 0;
        to = null;
        from = feet;
        if (g.at(feet) != Kind.PORTAL) to = Walk.next(g, feet, goal);
        else if (leads(g, feet) != null) to = leads(g, feet);
        // To the other side of the portal it goes through it.
        if (to == null && g.at(feet) != Kind.PORTAL) for (Side s : Side.FLAT) if (to == null && g.at(feet.to(s)) == Kind.PORTAL && leads(g, feet.to(s)) != null) to = feet.to(s);
        if (to != null) return Walk.to(g, to, feet);
        failed = true;
        return Act.still(g);
    }

    /** The way out of the portal there that leads to where it goes, or null. */
    private Cell leads(Game g, Cell portal) {
        for (Cell c : Walk.exits(g, portal)) if (c.equals(goal) || Walk.next(g, c, goal) != null) return c;
        return null;
    }
}
