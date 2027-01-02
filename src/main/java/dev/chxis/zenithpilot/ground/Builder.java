package dev.chxis.zenithpilot.ground;

/**
 * Builds and lights a portal, or digs a way up or to the side, one step after the other. A step only counts when the server has answered
 * and the world is like that, and then the plan looks at the world again for the next one.
 */
public final class Builder {
    public enum State { WORKING, DONE, FAILED }

    /** What to do next, seen from where it stands. */
    interface Plan { PortalPlan.Job next(Game g, Cell feet); }

    /** The same step this often without anything changing. */
    private static final int TRIES = 3;
    /** Without an answer for this long, although the server is there, it is asked again. */
    private static final int NO_ANSWER = 100;
    /** Obsidian takes 9 seconds without Efficiency. */
    private static final int LONGEST_DIG = 600, LONGEST_PLANT = 150, LONGEST_WALK = 200, LONGEST_STEP = 400, LONGEST_JUMP = 40, LIGHT_WAIT = 40;
    private static final int IN_FRONT = 6;
    /** Someone who stands where a block has to go mostly walks on. */
    private static final int WALKS_ON = 400;
    private static final float DOWN = 40;
    /** The portal comes with the fire, but gets here with the block updates. */
    private static final int AFTER_TRY = 20;

    /** Null when it isn't about a portal. */
    private final Frame frame;
    private final Plan plan;
    private final int pace;
    /** Null when it goes step by step. */
    private Burst burst;
    private int lightPace;
    private int age, firstBlock = -1, lit = -1;

    private PortalPlan.Job job;
    /** The number of the click that is waited for, or -1. */
    private int waiting = -1;
    private int waited, since = 100, ticks, tries, stood, jumped = -1;
    private int held;
    private boolean clicked;
    /** The step it is jumping up to. */
    private Cell up;
    private String failedStep = "", why = "";
    private State state = State.WORKING;

    /**
     * @param inside whether it stands in the portal at the end and gets carried through
     * @param pace   ticks from one step to the next, at least
     * @param quick  ticks from one block to the next when it builds it all from one place, or 0 for going step by step
     */
    public Builder(Frame frame, boolean inside, int pace, int quick) {
        this.frame = frame;
        plan = (g, feet) -> PortalPlan.next(g, frame, feet, inside, burst != null);
        this.pace = lightPace = pace;
        if (quick <= 0) return;
        burst = new Burst(frame, quick);
        lightPace = Math.min(pace, quick);
    }

    public Builder(DigUp up, int pace) { this((Plan) up, pace); }

    /** Anything that isn't about a portal. */
    Builder(Plan plan, int pace) {
        frame = null;
        this.plan = plan;
        this.pace = lightPace = pace;
    }

    public State state() { return state; }
    public String why() { return why; }
    public boolean waiting() { return waiting >= 0 || burst != null && burst.waiting(); }
    /** Ticks from its first block to the fire, or -1. */
    public int took() { return lit < 0 ? -1 : lit - firstBlock; }
    /** Whether it still builds from one place. */
    public boolean quick() { return burst != null; }
    /** Nothing is half done, so there is time to eat. */
    public boolean calm() { return state != State.WORKING || waiting < 0 && jumped < 0 && (job == null || job.what() == PortalPlan.What.WALK); }

    /** The next thing is the fire. */
    public boolean lights() { return waiting < 0 && job != null && job.what() == PortalPlan.What.LIGHT; }

    /** Something else needed the hands. It looks again at what to do. */
    public void again() {
        if (!waiting() && jumped < 0) job = null;
    }

    /** What the portal still needs that isn't there, or null. */
    public static String missing(Game g, Frame f) {
        int obsidian = Frame.OBSIDIAN.length - f.done(g), filler = f.complete(g) ? 0 : 4;
        if (g.has(Stuff.OBSIDIAN) < obsidian) return "Needs " + obsidian + " obsidian, has " + g.has(Stuff.OBSIDIAN);
        if (g.has(Stuff.FILLER) < filler && f.done(g) == 0) return "Needs " + filler + " " + Stuff.FILLER.name + ", has " + g.has(Stuff.FILLER);
        if (g.has(Stuff.PICKAXE) == 0) return "Needs a " + Stuff.PICKAXE.name;
        if (g.has(Stuff.LIGHTER) == 0) return "Needs " + Stuff.LIGHTER.name;
        return null;
    }

    /**
     * Once per tick, before the account moves.
     * @param alive whether the server still sends things
     */
    public Act tick(Game g, boolean alive) {
        since++;
        age++;
        if (lit < 0 && frame != null && firstBlock >= 0 && frame.lit(g)) lit = age;
        if (state != State.WORKING) return Act.still(g);
        if (waiting >= 0) return await(g, alive);
        if (jumped >= 0) return jump(g);
        // After joining it counts as on the ground at first, also in the air.
        stood = g.onGround() && Walk.stands(g) ? stood + 1 : 0;
        // From right against a step it only gets up there by going on in the air.
        if (up != null && !g.onGround()) return Walk.to(g, up, Walk.feet(g));
        up = null;
        if (stood < 2) return Act.still(g);
        if (job == null || job.what() == PortalPlan.What.WALK && ticks % 5 == 0) {
            if (since < pace * tries && job == null) return Act.still(g);
            var next = plan.next(g, Walk.feet(g));
            if (job == null || !job.equals(next)) ticks = job != null && next.what() == job.what() ? ticks : 0;
            job = next;
        }
        if (++ticks > (job.what() != PortalPlan.What.DIG ? LONGEST_STEP : job.with() == null ? LONGEST_PLANT : LONGEST_DIG)) return failed(g, job.what() == PortalPlan.What.DIG ? "a block didn't break" : "a step took too long");
        return switch (job.what()) {
            case DONE -> {
                // After digging it takes off from there, and half a step before the middle there may be something above it.
                // Pushed onto the edge of the frame, its feet count as inside while the middle isn't, and then nothing carries it over.
                boolean edge = frame != null && g.at(Walk.feet(g)) == Kind.PORTAL && g.at(Walk.at(g, g.x(), g.y(), g.z())) != Kind.PORTAL;
                Act settle = frame == null || edge ? settle(g) : null;
                yield settle != null ? settle : end(g, State.DONE, "");
            }
            case WAIT -> {
                job = null;
                yield Act.still(g);
            }
            case STUCK -> end(g, State.FAILED, job.why());
            case WALK -> walk(g);
            case DIG -> dig(g);
            case ALL -> all(g, alive);
            case PUT, LIGHT -> click(g);
            case STEP, TOP -> ready(g);
        };
    }

    private Act end(Game g, State how, String text) {
        state = how;
        why = text;
        return Act.still(g);
    }

    private Act walk(Game g) {
        Cell feet = Walk.feet(g);
        if (feet.equals(job.cell()) && Walk.inMiddle(g, feet)) {
            job = null;
            return Act.still(g);
        }
        if (ticks > LONGEST_WALK) return failed(g, "it couldn't walk there");
        // Walking around never goes through a portal, so the last step is only taken on purpose.
        boolean enter = g.at(job.cell()) == Kind.PORTAL && feet.distance(job.cell()) < 2;
        Cell to = enter ? job.cell() : Walk.next(g, feet, job.cell());
        if (to == null && job.cell().equals(Walk.off(g, feet))) to = job.cell();
        if (to == null) {
            job = null;
            return failed(g, "there is no way there");
        }
        Act go = Walk.to(g, to, feet);
        if (go.jump()) up = to;
        return go;
    }

    /** Everything else happens from the middle of a block. Null when it is there and stands still. */
    private Act settle(Game g) {
        Cell feet = Walk.feet(g);
        if (!Walk.inMiddle(g, feet)) return Walk.to(g, feet, feet);
        return Math.hypot(g.vx(), g.vz()) > 0.005 ? Act.still(g) : null;
    }

    private Act all(Game g, boolean alive) {
        if (!burst.waiting()) {
            if (!Walk.feet(g).equals(job.cell())) { // pushed away
                job = null;
                return Act.still(g);
            }
            Act settle = settle(g);
            if (settle != null) return settle;
        }
        Act act = burst.tick(g, alive);
        if (firstBlock < 0 && burst.clicks() > 0) firstBlock = age;
        if (burst.state() == Burst.State.WORKING) return act;
        // Taking away what grows there may be next, so it can be needed again.
        if (burst.state() == Burst.State.FAILED) burst = null;
        else burst = burst.again();
        job = null;
        since = 0;
        return act;
    }

    private Act click(Game g) {
        if (job.with() != null && g.has(job.with()) == 0) return end(g, State.FAILED, "it has no " + job.with().name + " left");
        Act settle = settle(g);
        if (settle != null) return settle;
        // A little beside the middle another point may be the one that can be seen.
        var here = job.what() == PortalPlan.What.PUT ? Reach.put(g, g.x(), g.eye(), g.z(), job.cell()) : null;
        var spot = here != null ? here : job.spot();
        Act look = aim(g, spot, g.eye());
        if (!g.hold(job.with()) || since < (job.what() == PortalPlan.What.LIGHT ? lightPace : pace) || ticks < 3) return look; // so that lights() is seen before
        if (job.what() == PortalPlan.What.PUT && g.taken(job.cell()) && held < WALKS_ON) {
            held++;
            ticks = 3;
            return look;
        }
        if (sees(g, spot)) {
            put(g);
            return look;
        }
        return ticks > NO_ANSWER ? failed(g, "it couldn't see where to click") : look;
    }

    private static Act aim(Game g, Reach.Spot s, double eye) {
        boolean below = Math.hypot(s.x() - g.x(), s.z() - g.z()) < 0.05;
        return Act.look(below ? g.yaw() : s.yaw(g.x(), g.z()), s.pitch(g.x(), eye, g.z()));
    }

    /** Whether the server sees us look at that side of that block, from where it knows us to be. */
    private static boolean sees(Game g, Reach.Spot s) {
        var hit = Reach.looking(g, g.x(), g.eye(), g.z(), g.yaw(), g.pitch());
        return hit != null && hit.on().equals(s.on()) && hit.side() == s.side() && Reach.distance(hit, g.x(), g.eye(), g.z()) <= Reach.FAR;
    }

    private void put(Game g) {
        var hit = Reach.looking(g, g.x(), g.eye(), g.z(), g.yaw(), g.pitch());
        boolean light = job.what() == PortalPlan.What.LIGHT;
        g.click(hit, light ? null : job.cell(), job.with() == Stuff.OBSIDIAN ? Kind.OBSIDIAN : job.with() == Stuff.CHEST ? Kind.PART : Kind.BLOCK);
        waiting = g.sequence();
        waited = since = 0;
        clicked = true;
        if (firstBlock < 0) firstBlock = age;
    }

    private Act dig(Game g) {
        if (g.at(job.cell()) == Kind.AIR) {
            waiting = g.sequence();
            waited = 0;
            return Act.still(g);
        }
        if (job.with() != null && g.has(job.with()) == 0) return end(g, State.FAILED, "it has no " + job.with().name + " left");
        Act settle = settle(g);
        if (settle != null) return settle;
        var spot = job.with() == null ? thin(g, job.cell(), job.spot().side()) : job.spot();
        // A plant in front of it is in the way too. It goes first, and has to be looked at itself: it may be as flat as snow.
        for (int i = 0; i < IN_FRONT; i++) {
            var first = Reach.ray(g, g.x(), g.eye(), g.z(), spot.x() - g.x(), spot.y() - g.eye(), spot.z() - g.z());
            if (first == null || first.on().equals(spot.on()) || g.at(first.on()) != Kind.PLANT) break;
            spot = thin(g, first.on(), first.side());
        }
        Act look = aim(g, spot, g.eye());
        // This one takes long, and an enderman mostly doesn't stay where it is.
        if (held < WALKS_ON && g.stares(look.yaw(), look.pitch())) {
            held++;
            ticks--;
            return Act.look(g.yaw(), DOWN);
        }
        if (job.with() != null && !g.hold(job.with()) || since < pace) return look;
        var hit = Reach.looking(g, g.x(), g.eye(), g.z(), g.yaw(), g.pitch());
        boolean there = Math.abs(look.pitch() - g.pitch()) < 0.3 && Math.abs(Math.IEEEremainder(look.yaw() - g.yaw(), 360)) < 0.3;
        boolean digs = there && hit != null && hit.on().equals(spot.on());
        return digs ? new Act(look.yaw(), look.pitch(), false, false, false, hit.on()) : look;
    }

    private static Reach.Spot thin(Game g, Cell c, Side side) {
        double[] m = g.middle(c);
        return new Reach.Spot(c, side, m[0], m[1], m[2]);
    }

    /** Looks where it will click, and jumps. */
    private Act ready(Game g) {
        if (g.has(job.with()) == 0) return end(g, State.FAILED, "it has no " + job.with().name + " left");
        Act settle = settle(g);
        if (settle != null) return settle;
        Act look = jumpLook(g);
        boolean there = Math.abs(look.pitch() - g.pitch()) < 0.1 && Math.abs(Math.IEEEremainder(look.yaw() - g.yaw(), 360)) < 0.1;
        if (!g.hold(job.with()) || since < pace || !there) return look;
        jumped = 0;
        clicked = false;
        return look.withJump();
    }

    private Act jumpLook(Game g) {
        if (job.what() == PortalPlan.What.STEP) return Act.look(g.yaw(), 90);
        return aim(g, job.spot(), PortalPlan.eyes(g, Walk.feet(g)) + PortalPlan.JUMP);
    }

    /** In the air, up to where it stands again. */
    private Act jump(Game g) {
        jumped++;
        Act look = Act.look(g.yaw(), g.pitch());
        if (!clicked && jumped > 1) {
            boolean step = job.what() == PortalPlan.What.STEP;
            if (step) {
                Cell below = job.cell().up(-1);
                boolean above = g.y() >= job.cell().y() + 1 && g.at(job.cell()) == Kind.AIR;
                if (above && sees(g, new Reach.Spot(below, Side.UP, 0, 0, 0))) put(g);
            } else if (sees(g, job.spot())) put(g);
            if (clicked) {
                // The answer is looked at once it stands.
                return look;
            }
        }
        if (g.onGround() && jumped > 3 || jumped > LONGEST_JUMP) {
            jumped = -1;
            if (!clicked) return failed(g, "it couldn't put a block while jumping");
        }
        return look;
    }

    private Act await(Game g, boolean alive) {
        if (alive) waited++;
        if (jumped >= 0) {
            // Still up there. It only goes on when it stands.
            jumped++;
            if (!g.onGround() && jumped < LONGEST_JUMP) return Act.still(g);
            jumped = -1;
        }
        boolean light = job.what() == PortalPlan.What.LIGHT;
        if (!g.answered(waiting)) {
            if (waited <= NO_ANSWER) return Act.still(g);
        } else {
            if (light && !frame.lit(g) && waited < LIGHT_WAIT) return Act.still(g);
            Kind now = light ? null : g.at(job.cell());
            boolean good = light ? frame.lit(g) : job.what() == PortalPlan.What.DIG ? now == Kind.AIR : job.with() == Stuff.CHEST ? g.enderChest(job.cell()) : now.firm();
            if (good) {
                waiting = -1;
                job = null;
                tries = held = 0;
                failedStep = "";
                return Act.still(g);
            }
            if (!light && waited < AFTER_TRY) return Act.still(g);
        }
        waiting = -1;
        return failed(g, "the server didn't accept a step");
    }

    /** Tries again, slower each time, and gives up when nothing helps. */
    private Act failed(Game g, String text) {
        String step = job == null ? text : job.what() + " " + job.cell();
        tries = step.equals(failedStep) ? tries + 1 : 1;
        failedStep = step;
        job = null;
        since = 0;
        if (tries >= TRIES) return end(g, State.FAILED, text + " " + TRIES + " times");
        return Act.still(g);
    }
}
