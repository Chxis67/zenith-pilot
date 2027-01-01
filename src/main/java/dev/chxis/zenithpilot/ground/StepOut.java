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
    private boolean dry;

    public StepOut(Cell goal) { this(goal, false); }
    public StepOut(Cell goal, boolean dry) {
        this.goal = goal;
        this.dry = dry;
    }

    public boolean done() { return outside >= OUTSIDE; }
    public boolean failed() { return failed; }

    public Act tick(Game g) {
        if (++ticks > LONGEST) failed = true;
        boolean wet = dry && Arrival.flows(g, goal);
        if (ticks == 1 && wet) dry = false; // it knew that
        else if (wet) failed = true;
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
        else for (Cell c : Walk.exits(g, feet)) if (to == null && (c.equals(goal) || Walk.next(g, c, goal) != null)) to = c;
        if (to != null) return Walk.to(g, to, feet);
        failed = true;
        return Act.still(g);
    }
}
