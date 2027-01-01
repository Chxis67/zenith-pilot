package dev.chxis.stashfinder.follow;

import dev.chxis.stashfinder.core.Vec2;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;

/** Decides where to fly to follow a trail of old chunks. Knows nothing about Minecraft, so it can be simulated. */
public final class TrailBrain {
    public enum Follow { BOTH, OLD_ONLY, ANCIENT_ONLY }
    /** What to do once the trail has really ended. */
    public enum AtEnd { SPIRAL, FIND_NEW_TRAIL, SAVED_BRANCH, FINISH }
    /** Which saved branch comes first. The others stay saved. */
    public enum BranchOrder { NEAREST, FIRST_FOUND, /** Close by, and rather away from the middle of the world than towards it. */ OUTWARDS }

    public enum Phase { LOOKING, FOLLOWING, CROSSING, LOST, SPIRALLING, SWEEPING, TO_BRANCH, FINISHED }
    public enum EventType { FOUND, LOST, FOUND_AGAIN, ENDED, BRANCH_SAVED, BRANCH_TAKEN, FINISHED, /** Someone stood still or logged in here; the middle of the square that left. */ STOPPED,
        /** The trail goes back and forth, and there is no better one to take. */ ZIGZAG, /** It does, and we leave it for a better one. */ LEFT,
        /** We had gone on along a trail that only crosses ours, and turn back to ours. */ CORRECTED }

    /** @param followed blocks of trail followed so far */
    public record Event(EventType type, Vec2 at, double followed) { }

    /** @param heading Minecraft yaw to continue in from there */
    public record Branch(Vec2 at, float heading) { }

    /**
     * @param searchRadius  chunks to search outwards before giving up, or 0 to never give up
     * @param leaveZigzags  leave a trail that goes back and forth when a better one is known, and come back when there is none left
     */
    public record Options(Follow follow, AtEnd atEnd, int searchRadius, BranchOrder order, boolean leaveZigzags) {
        public Options(Follow follow, AtEnd atEnd, int searchRadius, BranchOrder order) { this(follow, atEnd, searchRadius, order, false); }
        public Options(Follow follow, AtEnd atEnd, int searchRadius) { this(follow, atEnd, searchRadius, BranchOrder.NEAREST); }
    }

    /**
     * Everything needed to go on after a restart. Plain data, saved as JSON.
     * @param branches in the order they were found
     * @param stops    middles of the squares already told about, or null in files from before 1.8.1
     */
    public record Memory(Vec2 lastTrail, float heading, double followed, List<Branch> branches, List<Vec2> recentPath, List<Vec2> stops) {
        public Memory(Vec2 lastTrail, float heading, double followed, List<Branch> branches, List<Vec2> recentPath) { this(lastTrail, heading, followed, branches, recentPath, null); }
    }

    /**
     * @param yaw      yaw to turn towards; the caller limits the turn rate
     * @param events   what happened this tick, usually empty
     * @param route    the planned way ahead in blocks, for drawing
     */
    public record Output(float yaw, Phase phase, List<Event> events, List<Vec2> route, List<Branch> branches) { }

    /** Blocks between the points of the path that is remembered, and how many are saved. */
    private static final double PATH_STEP = 64;
    private static final int PATH_POINTS = 300, MAX_BRANCHES = 512, MAX_HINTS = 64;
    /** No new chunk for this long means the server lags, and nothing can be concluded. */
    private static final long LAG_MS = 1500;
    private static final int PLAN_TICKS = 4;
    /** Chunks. Closer to the trail than this counts as following it. */
    private static final double ON_TRAIL = 6;
    /** Chunks. What is further away than this won't be received any more, so a side trail there is a branch we skipped. */
    private static final double OUT_OF_VIEW = 11.5;

    /** Chunks past the end of the trail before it counts as lost. */
    private static final double COAST = 10;
    private static final double WIDER = 1.15;
    /** Blocks to look along the edge of an explored area. */
    private static final double MAX_EDGE = 6400;

    /** Chunks. Tighter circles than this cost Pitch40 height. */
    private static final double WAIT_RADIUS = 8.5;
    /** Chunks around the player that count as arriving, also when we knew them from an earlier flight. */
    private static final int NEAR = 12;
    /** Chunks a branch must be behind us before it is reported, so it isn't the tip of a corner we just cut. */
    private static final double REPORT = 15;
    /** Blocks after an explored area where its corners and sides look too much like trails to report one. */
    private static final double AFTER_BLOCK = 900;
    /** Trails up to this many chunks wide are ordinary ones. */
    private static final double ORDINARY = 9.5;
    /** Trail chunks within 6 on a trail 8 to 9 wide. */
    private static final int NINE = 90;
    /** Degrees of turning that weigh as much as a chunk of way, when searching along an edge. */
    private static final double TURN_COST = 3;
    /** Chunks we go for trail that we saw but never followed. */
    private static final double LOOSE_RANGE = 280;
    /** Blocks we fly on before a branch is reported. */
    private static final double REPORT_AFTER = 700;
    /** Blocks we go back for something that may be a trail. */
    private static final double HINT_RANGE = 5000;
    /** Added to the heading of a hint in the saved memory: the same direction, but tells it from a real branch. */
    private static final float HINT = 720;
    /** The same for a square whose far side we never saw. */
    private static final float UNSURE = 2 * HINT;
    /** The same for a zigzag we left. */
    private static final float LEFT = 3 * HINT;
    /** Blocks we fly at most to swap a zigzag for something better. About a quarter of an hour. */
    private static final double SWAP_RANGE = 25_000;
    /** Blocks of extra way that a trail towards the middle of the world counts as. */
    private static final double INWARDS = 8000;
    /** Blocks we fly on before we look back for squares, so that all we'll see of them has arrived. */
    private static final double LOOK_BACK = 700;

    private enum Mode { START, FOLLOW, AROUND, SEARCH, BRANCH, DONE }
    private record Sample(double x, double z, int cells) { }
    private static final class Hint {
        final Branch branch;
        int clear;
        /** In a square where someone stood, and something may leave from its far side. */
        boolean square;
        /** Blocks flown when it was clear for the first time. */
        double since;
        Hint(Branch branch) { this.branch = branch; }
        Hint(Branch branch, boolean square) { this(branch); this.square = square; if (square) clear = NEVER; }
    }
    /** Hints with this never become a branch. */
    private static final int NEVER = Integer.MIN_VALUE / 2;

    private final Grid grid = new Grid();
    private final Planner planner = new Planner(grid);
    private final List<Event> events = new ArrayList<>();
    private final List<Branch> branches = new ArrayList<>();
    /** What may be a side trail but doesn't look clear enough to report. Flown when no real branch is left. */
    private final List<Hint> hints = new ArrayList<>();
    /** Where branches were reported, so no place is reported twice. */
    private final Deque<Branch> reported = new ArrayDeque<>();
    /** Zigzags we left for something better, where we stopped following them. */
    private final List<Branch> left = new ArrayList<>();
    private final TrailShape shape = new TrailShape();
    /** The way along this trail as x, z, blocks followed and width, a chunk or more between points, to look back at crossings. */
    private final List<double[]> trace = new ArrayList<>();
    /** The next point of it to look back at, and the points of the crossing it is at. */
    private int looked;
    private final List<double[]> crossing = new ArrayList<>();
    /** How many of these had ways out to four sides. */
    private int crossed;
    /** Crossings we have looked back at. */
    private final Deque<double[]> crossings = new ArrayDeque<>();
    /** Share of this trail's chunks from before 1.17. */
    private double ancient = -1;
    /** Its width where nothing crosses it, in chunks. */
    private double ownWidth = 7;
    /** Blocks followed when it last looked like itself, with nothing beside it. */
    private double ownAt = -1e9;
    /** Where that was, and the direction we flew in there, or null. */
    private double[] clean;
    /** Works out which way is ours at a crossing, some of it every tick, and whether it still does. */
    private Crossing looking;
    private boolean thinking;
    private double lookingX, lookingZ;
    private static final int STEPS_A_TICK = 3;
    /** The circle around the crossing we are looking at. */
    private Search around;
    /** The place where our trail may go on after a gap, and its direction, or null when we circle because of a crossing. */
    private double[] straight;
    /** The same for a place that we haven't looked at closely yet. */
    private double[] stop;
    /** After it: 2 on the way back to the crossing, 1 from there to where we were, and 0 otherwise. */
    private int returning;
    /** We said that this trail is a zigzag. */
    private boolean toldShape;
    private final Deque<Vec2> path = new ArrayDeque<>(), uncommitted = new ArrayDeque<>();
    private final Deque<Sample> samples = new ArrayDeque<>();

    private final Stops stops = new Stops();
    /** Where someone stood, so it is told once, and the way flown before a restart, where that was already told. */
    private final Deque<Stops.Square> squares = new ArrayDeque<>();
    private List<Vec2> before = List.of();
    /** Middles of the squares that were told about, also before a restart. */
    private final Deque<Vec2> toldStops = new ArrayDeque<>();
    /** Places we flew past, as x, z and blocks flown, to look for squares there later. */
    private final Deque<double[]> looks = new ArrayDeque<>();
    /** How wide the trail usually is, in chunks. */
    private double usualAcross = 7;

    private Mode mode = Mode.START;
    private Phase shown = Phase.LOOKING;
    private AtEnd ending;
    private long now, lastChunk = -1, startedAt = -1;
    private int ticks, sincePlan = PLAN_TICKS;
    private boolean changed;
    /** The player, in chunks. */
    private double px, pz, speed = 1.35;
    private Vec2 last;

    /** Direction the trail goes and a point it went through, taken where it was clear. */
    private double dirX, dirZ, lineX, lineZ;
    /** The same from before the trail got wider, and blocks flown since it last was wider. */
    private double[] trunk;
    private double sinceWide = 1e9;
    /** The trail cell we are at, and the middle of the trail there. */
    private double bodyX, bodyZ, lastX, lastZ;
    /** Trail cells around us, for the last chunks flown. */
    private final int[] widths = new int[45];
    private int widthCount, clearRun;
    /** Where we were heading at the last plan. */
    private int goalX, goalZ;
    private boolean hasGoal;
    /** Past the goal with nothing received there yet. */
    private boolean waiting;
    private int waitSide = 1;
    /** Blocks flown near the goal without it being received, and since the last new piece of trail. */
    private double nearGoal, idle;
    /** How often the goal has jumped lately. */
    private double switches;
    private double followed, confirmAt;
    /** Up to where we have counted that, or null when we have just joined the trail. */
    private double[] counted;
    /** False from seeing a trail again until we have really followed it for a bit. */
    private boolean confirmed;
    private EventType found = EventType.FOUND;
    /** We told about a trail, but not yet that it ended. */
    private boolean unended;
    private boolean area;
    /** On a trail so wide (10 to 25 chunks) that all we see may be trail. Samples since we joined it, and how many of them were like that. */
    private boolean broad;
    private int joinSamples, joinWide, joinNine, slimRun;
    private double wideRun, lastAcross;
    /** What we took for the sides of a wide trail lately, as x and z. */
    private final Deque<int[]> sides = new ArrayDeque<>();
    private final Mouth[] mouths = {new Mouth(-1), new Mouth(1)};
    /** One side of a wide trail: a side trail is where its edge goes missing for a while. */
    private static final class Mouth {
        final int side;
        /** Chunks to the edge when we last saw it, and samples it was there and gone. */
        double edge;
        int seen, open, closed;
        double x, z, dx, dz, endX, endZ;
        Mouth(int side) { this.side = side; }
    }
    /** Where we last took up a trail, and where that turned out to be nothing, how many times in a row. */
    private double joinX, joinZ, joinBy, scrapX = 1e9, scrapZ;
    private boolean arrived;
    private int scraps;
    /** Which way we are flying. */
    private double goX, goZ;
    private double flown, branchNear;
    /** Loose ends we went to, and how many of them in a row led nowhere. */
    private final Deque<double[]> tried = new ArrayDeque<>();
    private int looseTries;
    private double looseAt = -1e9;
    private Follow follow = Follow.BOTH;
    private BranchOrder order = BranchOrder.NEAREST;
    private int searchRadius;
    private double sinceBlock = 1e9, sinceArea = 1e9, areaX, areaZ, areaDirX, areaDirZ, edgeFlown;
    private boolean areaEnd;
    /** Places at the edge of an explored area where it goes on into the unseen. */
    private final List<int[]> edges = new ArrayList<>();
    private double backX, backZ, backDirX, backDirZ;
    private boolean hasBack;
    /** Where we first joined the trail and which way we went, or null. */
    private double[] home;
    /** The way we looked at the start may be far off, so the first piece of trail tells which way it goes. */
    private boolean homeSure;
    private final boolean restored;
    private Vec2 origin;
    /** Blocks followed when we went on after a restart. */
    private double resumedAt = -1e9;
    private float startYaw;
    private Search search;
    private Branch branch;
    /**
     * The branch we went to lies at a square where someone stood, so what we find there is most likely only that
     * square, and where we lose it again is an x, z to compare with. Then circling once is enough: the spiral
     * after it took minutes and found nothing in the test worlds, while trails leaving the square were found
     * while circling. Null when the branch is anywhere else.
     */
    private double[] checking;
    /** The branch was at a square when we went there; one we only see later counts from where we lose it. */
    private boolean checkingSquare;
    /** Circling once where we checked a square: no spiral after it. */
    private boolean quick;
    /** Chunks from where we checked a square within which losing the trail counts as having checked it. */
    private static final double QUICK_RANGE = 30;
    private List<double[]> route = List.of();
    private float wanted;

    /** @param memory from an earlier run to go on with, or null to start on the trail in the direction of yaw */
    public TrailBrain(Vec2 start, float yaw, Memory memory) {
        origin = start;
        startYaw = wanted = yaw;
        restored = memory != null && memory.lastTrail() != null;
        px = lastX = start.x() / 16;
        pz = lastZ = start.z() / 16;
        if (restored) {
            origin = memory.lastTrail();
            lastX = origin.x() / 16;
            lastZ = origin.z() / 16;
            startYaw = memory.heading();
            followed = resumedAt = memory.followed();
            if (memory.branches() != null) for (Branch b : memory.branches()) {
                if (b.heading() > UNSURE + 360) left.add(new Branch(b.at(), b.heading() - LEFT));
                else if (b.heading() > HINT + 360) hints.add(new Hint(new Branch(b.at(), b.heading() - UNSURE), true));
                else if (b.heading() > 360) hints.add(new Hint(new Branch(b.at(), b.heading() - HINT)));
                else branches.add(b);
            }
            reported.addAll(branches);
            if (memory.stops() != null) toldStops.addAll(memory.stops());
            if (memory.recentPath() != null) {
                path.addAll(memory.recentPath());
                before = memory.recentPath().stream().filter(p -> p.distance(origin) > LOOK_BACK).toList();
                if (path.size() > 1) {
                    // Behind the first point we know lies where we came from.
                    Vec2 a = memory.recentPath().get(0), b = memory.recentPath().get(1);
                    double l = Math.max(1, a.distance(b));
                    home = new double[]{a.x() / 16, a.z() / 16, (b.x() - a.x()) / l, (b.z() - a.z()) / l};
                    homeSure = true;
                }
                grid.follow(memory.recentPath().stream().filter(p -> p.distance(origin) > 100).toList());
                retrace(memory.recentPath());
            }
        }
        face(startYaw);
        lineX = bodyX = lastX;
        lineZ = bodyZ = lastZ;
    }

    /** The way we came before a restart, so a crossing that we were looking at then is looked at again. */
    private void retrace(List<Vec2> way) {
        double at = followed;
        Vec2 from = origin;
        for (int i = way.size() - 1; i >= 0 && followed - at < RETRACE; i--) {
            Vec2 to = way.get(i);
            double d = from.distance(to);
            if (d > 2.5 * PATH_STEP) break; // it didn't fly from there to here along the trail
            int n = (int) Math.ceil(d / 16);
            for (int k = 0; k < n; k++) trace.add(new double[]{(from.x() + (to.x() - from.x()) * k / n) / 16, (from.z() + (to.z() - from.z()) * k / n) / 16, at - d * k / n, Double.NaN});
            at -= d;
            from = to;
        }
        Collections.reverse(trace);
    }

    private void face(float yaw) {
        dirX = -Math.sin(Math.toRadians(yaw));
        dirZ = Math.cos(Math.toRadians(yaw));
    }

    private static float yaw(double dx, double dz) { return (float) Math.toDegrees(Math.atan2(-dx, dz)); }

    /** New or changed knowledge about a chunk. Call before tick. */
    public void chunk(int x, int z, Cell cell) {
        // An area we know from before gives nothing new, but its chunks still arrive, and that is what we wait for.
        if (cell != null && cell != Cell.UNSEEN && Math.max(Math.abs(x - px), Math.abs(z - pz)) <= NEAR) lastChunk = now;
        if (grid.set(x, z, cell, now)) changed = true;
    }

    /**
     * Once per game tick while gliding.
     * @param velocity blocks per tick, horizontal
     * @param turnRate degrees per tick the flight allows on average, for planning
     */
    public Output tick(long timeMs, Vec2 position, Vec2 velocity, float yaw, double turnRate, Options options) {
        events.clear();
        if (!Double.isFinite(position.x()) || !Double.isFinite(position.z())) return new Output(wanted, phase(), List.of(), List.of(), List.copyOf(branches));
        if (!Double.isFinite(velocity.x()) || !Double.isFinite(velocity.z())) velocity = new Vec2(0, 0);
        now = Math.max(now, timeMs);
        px = position.x() / 16;
        pz = position.z() / 16;
        double v = Math.hypot(velocity.x(), velocity.z());
        if (v < 20) speed += (Math.max(0.3, v) - speed) * 0.05;
        if (v > 0.1) { goX = velocity.x() / v; goZ = velocity.z() / v; }
        double moved = last == null ? 0 : position.distance(last);
        if (moved > 64) moved = 0;
        last = position;
        boolean fresh = lastChunk >= 0 && now - lastChunk < LAG_MS;
        if (startedAt < 0 && lastChunk >= 0) startedAt = now;
        // While circling a crossing we stand still, as far as the trail is concerned.
        double on = mode == Mode.AROUND ? 0 : moved;
        if (fresh) idle += on;
        // Without any chunks it may be lag, so wait longer, but not forever: a chunk can get lost too.
        if (mode != Mode.AROUND && hasGoal && (waiting || fresh && Math.hypot(goalX + .5 - px, goalZ + .5 - pz) < 5)) nearGoal += waiting ? moved * (fresh ? .5 : .12) : moved;
        sinceArea += on;
        sinceBlock += on;
        flown += moved;
        follow = options.follow();
        order = options.order();
        switches *= 0.9985;
        sinceWide += on;
        if (areaEnd) edgeFlown += on;
        if (mode == Mode.BRANCH && branch.at().distance(position) < 192) branchNear += moved;
        if (++ticks % 200 == 0) forget();
        searchRadius = options.searchRadius();
        if (mode != Mode.START && mode != Mode.DONE) {
            if (looks.isEmpty() || flown - looks.peekLast()[2] >= 64) looks.add(new double[]{px, pz, flown});
            if (flown - looks.peek()[2] > LOOK_BACK) { double[] l = looks.poll(); lookBack(l[0], l[1]); }
        }

        if (ending != null && ending != options.atEnd()) {
            // Changed while searching.
            if (mode == Mode.DONE || mode == Mode.SEARCH && search.kind != Search.Kind.RING) end(options);
            ending = options.atEnd();
        }
        for (int i = 0; i < STEPS_A_TICK && thinking; i++) thinking = looking.step();
        sincePlan++;
        if (sincePlan >= (changed ? PLAN_TICKS : 3 * PLAN_TICKS)) {
            sincePlan = 0;
            changed = false;
            planner.load((int) Math.floor(px), (int) Math.floor(pz), options.follow());
            switch (mode) {
                case START -> start(options);
                case FOLLOW -> { follow(options); if (!wrongWay()) judge(options); }
                case SEARCH -> { if (fresh) seek(); }
                case BRANCH -> arrive(options);
                case AROUND, DONE -> { }
            }
        }

        double lag = 10; // an elytra keeps sliding the old way, so aim from where we will be
        double ax = px + velocity.x() * lag / 16, az = pz + velocity.z() * lag / 16;
        double ahead = Math.max(3, speed * 45 / 16);
        double[] aim = switch (mode) {
            case START -> restored || trailAt != null ? trailAt() : null;
            case FOLLOW -> along(ax, az, ahead);
            case AROUND -> around(ahead, fresh);
            case SEARCH -> searching(ahead, turnRate, fresh, options);
            case BRANCH -> new double[]{branch.at().x() / 16, branch.at().z() / 16};
            case DONE -> search.aim(px, pz, ahead, 1, false);
        };
        if (aim == null) wanted = mode == Mode.START ? startYaw : wanted;
        else if (Math.hypot(aim[0] - ax, aim[1] - az) > 0.5) wanted = yaw(aim[0] - ax, aim[1] - az);
        return new Output(wanted, phase(), List.copyOf(events), drawn(aim), List.copyOf(branches));
    }

    /** Everything needed to go on after a restart. */
    public Memory memory() {
        // On the way to a branch that is where to go on.
        if (mode == Mode.BRANCH) return new Memory(branch.at(), branch.heading(), followed, saved(), List.copyOf(path), List.copyOf(toldStops));
        return new Memory(blocks(lastX, lastZ), yaw(dirX, dirZ), followed, saved(), List.copyOf(path), List.copyOf(toldStops));
    }

    private List<Branch> saved() {
        List<Branch> l = new ArrayList<>(branches);
        for (Hint h : hints) l.add(new Branch(h.branch.at(), h.branch.heading() + (h.square ? UNSURE : HINT)));
        for (Branch b : left) l.add(new Branch(b.at(), b.heading() + LEFT));
        return List.copyOf(l);
    }

    /** A branch of a {@link Memory} as a place and a direction, also one that was left for a better trail, or null when it was only a guess. */
    public static Branch sure(Branch b) { return b.heading() > UNSURE + 360 ? new Branch(b.at(), b.heading() - LEFT) : b.heading() > 360 ? null : b; }

    private static Vec2 blocks(double x, double z) { return new Vec2(x * 16, z * 16); }

    private Phase phase() {
        if (mode == Mode.FOLLOW && confirmed) shown = area || areaEnd ? Phase.CROSSING : Phase.FOLLOWING;
        else if (mode == Mode.AROUND) shown = Phase.CROSSING;
        else if (mode == Mode.SEARCH) shown = switch (search.kind) {
            case RING -> Phase.LOST;
            case SPIRAL -> Phase.SPIRALLING;
            case SWEEP -> Phase.SWEEPING;
        };
        else if (mode == Mode.BRANCH) shown = Phase.TO_BRANCH;
        else if (mode == Mode.DONE) shown = Phase.FINISHED;
        return shown;
    }

    private List<Vec2> drawn(double[] aim) {
        List<Vec2> l = new ArrayList<>();
        if (mode == Mode.FOLLOW) for (double[] p : route) l.add(blocks(p[0], p[1]));
        else if (aim != null) { l.add(last); l.add(blocks(aim[0], aim[1])); }
        return l;
    }

    private void event(EventType t, double x, double z) {
        // Whatever makes us give up a trail for a branch, say where it ended first.
        if (t == EventType.BRANCH_TAKEN && unended) events.add(new Event(EventType.ENDED, blocks(lastX, lastZ), followed));
        if (t != EventType.BRANCH_SAVED && t != EventType.STOPPED && t != EventType.ZIGZAG && t != EventType.LEFT) unended = t == EventType.FOUND || t == EventType.FOUND_AGAIN || t == EventType.LOST;
        events.add(new Event(t, blocks(x, z), followed));
    }

    // ---- beginning ----

    /** Where the trail was seen while still looking for the first one. */
    private double[] trailAt;

    private double[] trailAt() { return trailAt != null ? trailAt : new double[]{lastX, lastZ}; }

    private void start(Options options) {
        if (lastChunk < 0) return;
        if (restored && Math.hypot(lastX - px, lastZ - pz) > 6) return;
        // The first chunks come in any order, so wait until the picture is complete.
        if (planner.known((int) Math.floor(px), (int) Math.floor(pz), 6) < 0.8 && now - startedAt < 6000) return;
        int at = restored ? planner.nearest(lastX, lastZ, 8, false) : planner.nearest(px, pz, 24, false);
        if (at < 0) {
            trailAt = null;
            if (restored) { confirmed = true; lose(options); }
            else if (Math.hypot(px - origin.x() / 16, pz - origin.z() / 16) > 64) {
                search = new Search(px, pz, dirX, dirZ, ringRadius(1.5));
                search.start(Search.Kind.SPIRAL);
                mode = Mode.SEARCH;
                confirmed = false;
                ending = options.atEnd();
            }
            return;
        }
        double x = planner.x(at) + .5, z = planner.z(at) + .5;
        trailAt = new double[]{x, z};
        if (Math.hypot(x - px, z - pz) > 8) return; // see more of it first
        planner.search(at);
        if (!planner.splitBack(at, dirX, dirZ) && planner.splitBack(at, -dirX, -dirZ)) { dirX = -dirX; dirZ = -dirZ; }
        join(x, z);
        back(x, z);
        if (!restored) home = new double[]{x, z, dirX, dirZ};
        confirmed = true;
        event(restored ? EventType.FOUND_AGAIN : EventType.FOUND, x, z);
        follow(options);
    }

    /** Remembers that the trail behind here is where we came from. */
    private void back(double x, double z) {
        hasBack = true;
        backX = x;
        backZ = z;
        backDirX = dirX;
        backDirZ = dirZ;
    }

    /** Take up following at a trail cell; dirX and dirZ say which way. */
    private void join(double x, double z) {
        mode = Mode.FOLLOW;
        arrived = false;
        joinSamples = joinWide = joinNine = slimRun = 0;
        wideRun = 0;
        for (Mouth m : mouths) m.seen = m.open = 0;
        joinBy = flown + 2 * 16 * Math.hypot(x - px, z - pz) + 1600;
        joinX = x;
        joinZ = z;
        bodyX = lineX = x;
        bodyZ = lineZ = z;
        samples.clear();
        counted = null;
        trunk = null;
        hasGoal = false;
        nearGoal = idle = 0;
        area = areaEnd = false;
        edges.clear();
        sinceArea = 1e9;
        route = List.of(new double[]{x, z});
    }

    // ---- following ----

    private void follow(Options options) {
        int body = planner.nearest(bodyX, bodyZ, 6, false);
        if (body < 0) {
            // Too far away to see it, or it turned out to be nothing.
            route = List.of(new double[]{bodyX, bodyZ});
            if (Math.hypot(bodyX - px, bodyZ - pz) < 4) lose(options);
            return;
        }
        if (!confirmed && !arrived) {
            // Seen from far away: go there before deciding whether it leads anywhere.
            double away = Math.hypot(joinX - px, joinZ - pz);
            if (away > ON_TRAIL && flown < joinBy) { route = List.of(new double[]{joinX, joinZ}); return; }
            arrived = true;
            lastX = joinX;
            lastZ = joinZ;
        }
        if (hasBack) planner.spreadBack(backX, backZ, backDirX, backDirZ, 24);
        planner.search(body);
        int at = planner.nearest(px, pz, 1e6, true);
        if (at != body) planner.search(at);
        double x = planner.x(at) + .5, z = planner.z(at) + .5;
        if (Math.hypot(x - px, z - pz) <= ON_TRAIL) progress(x, z);

        List<Planner.Exit> exits = planner.exits(lineX, lineZ, dirX, dirZ, areaEnd, hasGoal ? planner.at(goalX, goalZ) : -1, broad);
        Planner.Exit best = null;
        double min = Double.MAX_VALUE;
        for (var e : exits) {
            // Known further than we look here: only a trail when more of it is unvisited than a bit of the side of what we flew.
            boolean far = planner.border(e.goal());
            if (far && e.unvisited() < 12) continue;
            if (broad && leadsBack(e)) continue;
            if (skipped(e) && (e.strip() || !areaEnd) || !e.strip() && !far && areaEnd && !e.edge()) continue;
            double s = score(e);
            // Almost out of sight: it would come and go while we turn.
            if (Math.hypot(planner.x(e.goal()) - px, planner.z(e.goal()) - pz) > 23 && !(hasGoal && passes(e.goal()))) s += 60;
            if (s < min) { min = s; best = e; }
        }
        // Rather a branch we saw on the way in than looking all along the edge.
        if (sinceArea < 400 || areaEnd) if (best == null || !best.strip() && deviation(best) > 50) for (var e : exits) {
            if (!e.strip() || e.unvisited() < 4) continue;
            double s = score(e);
            if (best == null || !best.strip() || s < min) { min = s; best = e; }
        }
        // Nothing straight ahead after an explored area: remember where, to look along its edge from there.
        if (sinceArea < 400 && !areaEnd && (best == null || !best.strip() && deviation(best) > 60)) {
            areaEnd = true;
            areaX = lastX;
            areaZ = lastZ;
            areaDirX = dirX;
            areaDirZ = dirZ;
            edgeFlown = 0;
        }
        for (var e : exits) if (e != best) maybeBranch(e, best);
        report(REPORT_AFTER);
        if (areaEnd && edgeFlown > MAX_EDGE && (best == null || !best.strip())) { lose(options); return; }
        if (area || areaEnd) for (var e : exits) if (e.edge()) remember(planner.x(e.goal()), planner.z(e.goal()));
        if (areaEnd && (best == null || !best.strip())) {
            int[] away = null;
            for (var i = edges.iterator(); i.hasNext(); ) {
                int[] c = i.next();
                if (!grid.open(c[0], c[1], options.follow())) { i.remove(); continue; }
                if (planner.reached(planner.at(c[0], c[1]))) continue;
                boolean same = hasGoal && Math.hypot(c[0] - goalX, c[1] - goalZ) <= 3;
                double s = edgeScore(c[0], c[1], Math.hypot(c[0] - px, c[1] - pz) * 1.1, same);
                if (s < min || best == null && away == null) { min = s; away = c; }
            }
            if (away != null) { across(away); return; }
        }
        if (best != null && !area && !areaEnd && planner.border(best.goal()) && deviation(best) > 45) {
            // The trail ends within what we knew already. Fly to that end before going back for another one.
            int end = planner.tail(3, lineX, lineZ, dirX, dirZ);
            if (end >= 0) {
                hasGoal = false;
                head(end, 0, 0);
                return;
            }
        }
        // Each time it changes its mind it gets harder to do it again.
        if (best != null && hasGoal && !passes(best.goal())) switches++;
        if (best != null) {
            head(best.goal(), best.ox(), best.oz());
            return;
        }
        int tail = planner.tail(6);
        if (tail >= 0) {
            hasGoal = false;
            head(tail, 0, 0);
            return;
        }
        // It ends here. Does it go on after a gap?
        Planner.Piece piece = null;
        min = 22;
        for (var p : planner.pieces(lastX, lastZ, 10)) {
            if (planner.reached(p.nearest()) || broad && beside(p)) continue;
            double s = p.distance() + angle(dirX, dirZ, planner.x(p.nearest()) + .5 - lastX, planner.z(p.nearest()) + .5 - lastZ) / 15;
            if (s < min) { min = s; piece = p; }
        }
        if (piece != null) { regain(piece); return; }
        // Or just beside what we flew over, where too little was received?
        int flank = planner.flank(lastX, lastZ, dirX, dirZ, 10);
        if (flank < 0) {
            if (Math.hypot(px - lastX, pz - lastZ) > COAST) { lose(options); return; }
            hasGoal = false;
            // Chunks we made ourselves can hide most of a trail that leaves along the edge of what we saw. Its crumbs show the way.
            double[] crumbs = planner.crumbs(lastX, lastZ, 12);
            if (crumbs != null) {
                double cx = crumbs[0] - lastX, cz = crumbs[1] - lastZ, l = Math.max(1, Math.hypot(cx, cz));
                route = List.of(new double[]{px, pz}, crumbs, new double[]{crumbs[0] + cx / l * 8, crumbs[1] + cz / l * 8});
                return;
            }
            // Straight on for a moment: most gaps are short.
            List<double[]> r = new ArrayList<>();
            for (int i = 0; i <= 16; i++) r.add(new double[]{lastX + dirX * i, lastZ + dirZ * i});
            route = r;
            return;
        }
        double dx = planner.x(flank) + .5 - lastX, dz = planner.z(flank) + .5 - lastZ, l = Math.max(.1, Math.hypot(dx, dz));
        head(flank, dx / l, dz / l);
    }

    /** We are at this trail cell. */
    private void progress(double x, double z) {
        bodyX = x;
        bodyZ = z;
        double sx = 0, sz = 0;
        int n = 0, gx = (int) Math.floor(x), gz = (int) Math.floor(z);
        for (int dz = -4; dz <= 4; dz++) for (int dx = -4; dx <= 4; dx++) {
            if (dx * dx + dz * dz <= 17 && planner.trail(planner.at(gx + dx, gz + dz))) { sx += gx + dx + .5; sz += gz + dz + .5; n++; }
        }
        double mx = sx / n, mz = sz / n;
        int gained = visit(mx, mz, 4.5) + visit(x, z, 2.5) + (broad ? visitAcross(x, z) : 0);
        if (gained > 0) idle = 0;
        // Circling over what we know must not turn the direction around.
        if (gained < (n < 30 ? 1 : 3)) return;
        double step = Math.hypot(mx - lastX, mz - lastZ);
        lastX = mx;
        lastZ = mz;
        Vec2 at = blocks(mx, mz);
        if (path.isEmpty() || path.peekLast().distance(at) >= PATH_STEP) {
            path.add(at);
            shape.add(at);
            uncommitted.add(at);
            if (!homeSure && home != null) {
                double hx = mx - home[0], hz = mz - home[1], l = Math.hypot(hx, hz);
                if (l > 9) { home = new double[]{home[0], home[1], hx / l, hz / l}; homeSure = true; }
            }
            if (path.size() > PATH_POINTS) path.poll();
        }
        int cx = (int) Math.floor(px), cz = (int) Math.floor(pz);
        int fill = planner.count(gx, gz, 8);
        double across = planner.width(x, z);
        boolean full = fill >= 172 || planner.count(gx, gz, 5) >= 80;
        if (joinSamples < 24) {
            joinSamples++;
            if (across < 12 && planner.count(gx, gz, 6) >= NINE) joinNine++;
            if (full || across > ORDINARY && across < 99) joinWide++;
            // At once when it looks so from the start. A junction may do that later on, so then it takes more.
            if (joinWide >= 4 && joinSamples <= 8 || joinWide >= 12 && joinWide * 4 >= joinSamples * 3) broad = true;
        }
        // Both sides in sight for a while, too far apart for an ordinary trail: it got wider.
        // An explored area changes its width all the time, and beside our own way it is only that trail and this one together.
        boolean steady = Math.abs(across - lastAcross) < 3.5;
        if (across < 99) { lastAcross = across; usualAcross += Math.max(-.3, Math.min(.3, across - usualAcross)); }
        wideRun = Math.max(0, Math.min(33, wideRun + (across < ORDINARY ? -2 : across > 24 ? -.5 : !steady ? -4 : flownBeside(x, z) ? -1 : 1)));
        if (wideRun >= 30 && !broad) { broad = true; areaEnd = false; edges.clear(); }
        slimRun = across < ORDINARY ? slimRun + 1 : full || across < 99 ? 0 : slimRun;
        if (slimRun >= 8 && broad) { broad = false; wideRun = 0; release(); }
        if (fill >= 180 && !broad) {
            sinceBlock = 0;
            // What we saw of it on the way in was probably its corner.
            for (Hint h : hints) if (!h.square && Math.hypot(h.branch.at().x() / 16 - gx, h.branch.at().z() / 16 - gz) < 45) h.clear = 0;
        }
        // On a trail just 9 to 11 wide everything around us is trail too, but we see both its sides. Two arms of a
        // sharp corner look the same, so it must have been that wide where we joined it.
        area = full && !broad && !(across < 12 && joinNine * 2 >= joinSamples);
        if (area) sinceArea = 0;

        if (trace.isEmpty() || Math.hypot(mx - trace.getLast()[0], mz - trace.getLast()[1]) >= 1) trace.add(new double[]{mx, mz, followed, across});
        if (trace.size() > 200) { trace.subList(0, 80).clear(); looked = Math.max(0, looked - 80); }
        Sample s = samples.peekLast();
        if (s != null && Math.hypot(mx - s.x, mz - s.z) < 1) return;
        if (step < 4 && counted != null) followed += Math.min(4, Math.hypot(mx - counted[0], mz - counted[1])) * 16;
        counted = new double[]{mx, mz};
        // Wider than usual means another trail joins or crosses, and then the direction is not to be trusted.
        int wide = planner.count(gx, gz, 6);
        widths[widthCount++ % widths.length] = wide;
        boolean clear = broad || wide < usualWidth() * WIDER && !area && planner.flanked(mx, mz);
        if (!confirmed && followed >= confirmAt) {
            confirmed = true;
            event(found, mx, mz);
        }
        if (wide >= usualWidth() * WIDER && !broad) sinceWide = 0;
        clearRun = clear ? clearRun + 1 : 0;
        if (areaEnd && clearRun >= 6) { areaEnd = false; edges.clear(); }
        if (broad) for (Mouth m : mouths) mouth(m, x, z);
        if (clear) {
            samples.add(new Sample(mx, mz, n));
            if (samples.size() > 40) samples.poll();
            line();
        }
        // A branch we have passed after all is none.
        branches.removeIf(b -> Math.hypot(b.at().x() / 16 - mx, b.at().z() / 16 - mz) < 3.5);
        hints.removeIf(h -> Math.hypot(h.branch.at().x() / 16 - mx, h.branch.at().z() / 16 - mz) < 3.5);
    }

    /** The middle one of the widths a while ago, so a trail joining slowly at a small angle doesn't drag it along. */
    private double usualWidth() {
        int n = Math.min(widthCount, widths.length), use = Math.max(Math.min(n, 5), n - 12);
        int[] w = new int[use];
        for (int i = 0; i < use; i++) w[i] = widths[(widthCount - n + i) % widths.length];
        java.util.Arrays.sort(w);
        return w[use / 2];
    }

    private int visit(double x, double z, double radius) {
        int gained = 0;
        int r = (int) Math.ceil(radius), gx = (int) Math.floor(x), gz = (int) Math.floor(z);
        for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) {
            int i = planner.at(gx + dx, gz + dz);
            if (!planner.trail(i) || Math.hypot(gx + dx + .5 - x, gz + dz + .5 - z) > radius || planner.visited(i)) continue;
            // Unseen chunks right ahead are where the trail goes on, however near. And an area may be left anywhere.
            if (((gx + dx + .5 - x) * dirX + (gz + dz + .5 - z) * dirZ > 1 || area || areaEnd) && planner.touchesUnseen(i)) continue;
            planner.visit(i);
            gained++;
        }
        return gained;
    }

    /** Did we fly past here before, not counting the last 20 chunks? */
    private boolean flownBeside(double x, double z) {
        int left = path.size() - 5;
        for (Vec2 p : path) if (left-- > 0 && Math.hypot(p.x() / 16 - x, p.z() / 16 - z) < 16) return true;
        return false;
    }

    /** On a wide trail everything beside and behind us, up to its edges or as far as it could go, counts as followed. */
    private int visitAcross(double x, double z) {
        double[] limit = {14, 14};
        for (int side = 0; side < 2; side++) for (int s = -6; s <= 2; s += 2) {
            double k = side == 0 ? -1 : 1;
            limit[side] = Math.min(limit[side], planner.side(x + dirX * s, z + dirZ * s, -dirZ * k, dirX * k, 14));
        }
        int gained = 0, gx = (int) Math.floor(x), gz = (int) Math.floor(z);
        for (int dz = -16; dz <= 16; dz++) for (int dx = -16; dx <= 16; dx++) {
            int i = planner.at(gx + dx, gz + dz);
            if (!planner.trail(i) || planner.visited(i)) continue;
            double along = dx * dirX + dz * dirZ, across = dz * dirX - dx * dirZ;
            if (along < -9 || along > 2 || dx * goX + dz * goZ > 2 || Math.abs(across) > limit[across < 0 ? 0 : 1] + 1) continue;
            planner.visit(i);
            sides.add(new int[]{gx + dx, gz + dz});
            if (sides.size() > 1500) sides.poll();
            gained++;
        }
        return gained;
    }

    /** An ordinary trail after all: what lies beside our way may be another one. */
    private void release() {
        for (int[] c : sides) {
            if (path.stream().noneMatch(p -> Math.hypot(p.x() / 16 - c[0] - .5, p.z() / 16 - c[1] - .5) < 5.5)) {
                grid.unflag(c[0], c[1], Grid.VISITED);
            }
        }
        sides.clear();
        changed = true;
    }

    /** Watches for side trails, whose far chunks we don't get to see on a wide trail. */
    private void mouth(Mouth m, double x, double z) {
        double ox = -dirZ * m.side, oz = dirX * m.side, edge = planner.side(x, z, ox, oz, 14);
        if (m.open == 0) {
            if (edge < 14) { m.edge = edge; m.seen++; m.x = x; m.z = z; m.dx = dirX; m.dz = dirZ; }
            else if (m.seen >= 3 && planner.trail(planner.at((int) Math.floor(x + ox * (m.edge + 2)), (int) Math.floor(z + oz * (m.edge + 2))))) { m.open = 1; m.closed = 0; }
            return;
        }
        double length = Math.hypot(x - m.x, z - m.z);
        if (angle(m.dx, m.dz, dirX, dirZ) > 25 || length > 30) { m.open = m.seen = 0; return; }
        if (edge > m.edge + 3) {
            if (planner.trail(planner.at((int) Math.floor(x + ox * (m.edge + 2)), (int) Math.floor(z + oz * (m.edge + 2))))) { m.open++; m.closed = 0; }
            return;
        }
        if (m.closed++ == 0) { m.endX = x; m.endZ = z; }
        if (m.closed < 3) return;
        length = Math.hypot(m.endX - m.x, m.endZ - m.z);
        boolean found = m.open >= 4 && length >= 6 && length <= 23;
        double hx = (m.x + m.endX) / 2 + ox * (m.edge + 4), hz = (m.z + m.endZ) / 2 + oz * (m.edge + 4);
        m.open = 0;
        m.seen = 3;
        if (!found) return;
        Hint h = new Hint(new Branch(blocks(hx, hz), yaw(ox, oz)));
        for (Hint o : hints) if (o.branch.at().distance(h.branch.at()) < 10 * 16) return;
        for (Branch b : branches) if (b.at().distance(h.branch.at()) < 10 * 16) return;
        h.clear = 2;
        h.since = flown;
        if (hints.size() >= MAX_HINTS) hints.remove(0);
        hints.add(h);
    }

    /** On a wide trail: is this only the side of what we flew along, that we didn't see on the way? */
    private boolean beside(Planner.Piece piece) {
        int other = 0;
        for (int c : planner.cells(piece)) if (along(c) == null && ++other >= 10) return false;
        return true;
    }

    /** The same for an exit: beside what we flew along, and the other way. */
    private boolean leadsBack(Planner.Exit e) {
        double[] way = along(e.goal());
        if (way == null || angle(way[0], way[1], e.ox(), e.oz()) < 80) return false;
        int other = 0;
        for (int dz = -10; dz <= 10; dz++) for (int dx = -10; dx <= 10; dx++) {
            int i = planner.at(planner.x(e.goal()) + dx, planner.z(e.goal()) + dz);
            if (planner.trail(i) && !planner.visited(i) && along(i) == null && ++other >= 8) return false;
        }
        return true;
    }

    /** Which way we flew past a cell some time ago, at most half a wide trail away from it, or null. */
    private double[] along(int cell) {
        double x = planner.x(cell) + .5, z = planner.z(cell) + .5, min = 14;
        double[] way = null;
        Vec2 before = null;
        for (Vec2 p : path) {
            double d = Math.hypot(p.x() / 16 - x, p.z() / 16 - z);
            if (before != null && d < min && Math.hypot(p.x() / 16 - lastX, p.z() / 16 - lastZ) > 8) { min = d; way = new double[]{p.x() - before.x(), p.z() - before.z()}; }
            before = p;
        }
        return way;
    }

    /** Direction of the longest straight piece of trail behind us, up to 12 chunks. */
    private void line() {
        Sample[] s = samples.toArray(new Sample[0]);
        Sample end = s[s.length - 1];
        Sample from = null;
        for (int i = s.length - 2; i >= 0; i--) {
            double dx = end.x - s[i].x, dz = end.z - s[i].z, l = Math.hypot(dx, dz);
            if (l > 14) break;
            boolean straight = true;
            for (int j = i + 1; j < s.length - 1 && straight; j++) {
                double ex = s[j].x - s[i].x, ez = s[j].z - s[i].z, t = (ex * dx + ez * dz) / Math.max(l, .1);
                straight = Math.abs(ex * dz - ez * dx) / Math.max(l, .1) < 1.2 && t > -1 && t < l + 1;
            }
            if (!straight) break;
            from = s[i];
        }
        if (from == null) return;
        double dx = end.x - from.x, dz = end.z - from.z, l = Math.hypot(dx, dz);
        if (l < 2.5) return;
        dirX = dx / l;
        dirZ = dz / l;
        lineX = end.x;
        lineZ = end.z;
        if (l > 7 && sinceWide > 30 * 16) trunk = new double[]{lineX, lineZ, dirX, dirZ};
    }

    private static double angle(double ax, double az, double bx, double bz) {
        return Math.toDegrees(Math.abs(Math.atan2(ax * bz - az * bx, ax * bx + az * bz)));
    }

    /** How far off the direction of the trail an exit is, in degrees. */
    private double deviation(Planner.Exit e) {
        double off = deviation(e, lineX, lineZ, dirX, dirZ);
        // Where trails run together the direction bends towards the other one. The trail that lies in line with ours from before is ours.
        double before = fromBefore(e);
        return before < 14 ? Math.min(off, before / 2) : off;
    }

    private double fromBefore(Planner.Exit e) {
        return trunk == null || sinceWide > 30 * 16 ? 180 : deviation(e, trunk[0], trunk[1], trunk[2], trunk[3]);
    }

    private double deviation(Planner.Exit e, double fromX, double fromZ, double dx, double dz) {
        double vx = planner.x(e.goal()) + .5 - fromX, vz = planner.z(e.goal()) + .5 - fromZ, l = Math.hypot(vx, vz);
        double out = e.ox() == 0 && e.oz() == 0 ? 0 : angle(dx, dz, e.ox(), e.oz());
        double share = l > 8 ? 0.7 : l > 4 ? 0.5 : 0;
        return share * angle(dx, dz, vx, vz) + (1 - share) * out;
    }

    private double score(Planner.Exit e) {
        double off = deviation(e);
        boolean same = hasGoal && passes(e.goal());
        double s = off + (broad ? Math.max(0, 8 - e.cells()) * 5 : 0) + Math.max(0, 4 - e.unvisited()) * 12 + e.holes() * 15 - (same && off < 100 ? 20 * switches : 0); // never stuck on going back
        if (!areaEnd && fromBefore(e) < 8) s -= 30;
        // Straight on is right even when it comes into view after we chose another way.
        if (!areaEnd && e.strip() && e.unvisited() >= 3 && off < 10) s -= 50;
        if (e.strip()) return s * (areaEnd ? 0.3 : 1) + 0.5 * e.length() - (same ? 30 : 0) - (area || areaEnd ? 30 : 0);
        if (!areaEnd && (off < 50 || !area)) return s + 0.5 * e.length() - (same ? 20 : 0);
        return edgeScore(planner.x(e.goal()), planner.z(e.goal()), e.length(), same) + (e.edge() ? 0 : 60);
    }

    /** The edge of an explored area: near ones first, but look to both sides of where we came out, and on that side before the others. */
    private double edgeScore(int x, int z, double length, boolean same) {
        double dx = x + .5 - areaX, dz = z + .5 - areaZ, d = areaEnd ? Math.hypot(dx, dz) : 0;
        double before = areaEnd ? Math.max(0, -6 - dx * areaDirX - dz * areaDirZ) : 0;
        // Turning around costs time, and with Pitch40 height too.
        double back = areaEnd && speed > 0.3 ? angle(goX, goZ, x + .5 - px, z + .5 - pz) / TURN_COST : 0;
        return 90 + length + d * d / 18 + 4 * before + back - (same ? 25 + 20 * switches : 0);
    }

    private void remember(int x, int z) {
        edges.removeIf(c -> (grid.get(c[0], c[1]) & (Grid.VISITED | Grid.DEAD)) != 0);
        for (int[] c : edges) if (Math.hypot(c[0] - x, c[1] - z) < 5) return;
        if (edges.size() >= 60) edges.remove(0);
        edges.add(new int[]{x, z});
    }

    /** Straight to a place at the edge that is too far away to plan the way. */
    private void across(int[] c) {
        if (hasGoal && Math.hypot(c[0] - goalX, c[1] - goalZ) > 3) switches++;
        hasGoal = true;
        waiting = false;
        goalX = c[0];
        goalZ = c[1];
        double dx = goalX + .5 - px, dz = goalZ + .5 - pz;
        int n = Math.max(1, (int) Math.hypot(dx, dz));
        List<double[]> r = new ArrayList<>();
        for (int i = 0; i <= n; i++) r.add(new double[]{px + dx * i / n, pz + dz * i / n});
        route = r;
    }

    /** Does the way to this cell lead past the goal we had? */
    private boolean passes(int cell) {
        double[] on = null;
        // A goal at the border of what we look at moves along with us, so compare where the way leads first.
        if (Math.hypot(goalX - px, goalZ - pz) > 20) for (double[] p : route) if (Math.hypot(p[0] - px, p[1] - pz) > 12) { on = p; break; }
        for (int i : planner.path(cell)) {
            double x = planner.x(i), z = planner.z(i);
            if (Math.hypot(x - goalX, z - goalZ) <= 3 || on != null && Math.hypot(x + .5 - on[0], z + .5 - on[1]) <= 3) return true;
        }
        return false;
    }

    /** A branch saved for later. Only one that turns back sharply is taken at once, since that is how a hairpin looks. */
    private boolean skipped(Planner.Exit e) {
        for (Branch b : branches) if (skipped(e, b)) return true;
        for (Hint h : hints) if (h.clear > 1 && skipped(e, h.branch)) return true;
        return false;
    }

    private boolean skipped(Planner.Exit e, Branch b) {
        if (Math.hypot(b.at().x() / 16 - planner.x(e.goal()) - .5, b.at().z() / 16 - planner.z(e.goal()) - .5) > 6) return false;
        double r = Math.toRadians(b.heading());
        return angle(dirX, dirZ, -Math.sin(r), Math.cos(r)) < 120;
    }

    private void maybeBranch(Planner.Exit e, Planner.Exit best) {
        // On ground we know from before the exit is far away and moves along with us, so take where the ways part.
        boolean far = planner.border(e.goal()) && e.unvisited() >= 12;
        int at = far ? planner.leaves(e) : e.goal();
        double x = planner.x(at) + .5, z = planner.z(at) + .5;
        if (!e.strip() || !far && !planner.touchesUnseen(e.goal()) || !(planner.narrow(e) || broad && planner.broadBranch(e)) || e.unvisited() < 3) return;
        double away = Math.hypot(x - px, z - pz);
        if (away < OUT_OF_VIEW || far && behindHome(x, z)) return;
        if (best != null && Math.hypot(planner.x(best.goal()) + .5 - x, planner.z(best.goal()) + .5 - z) < 7) return;
        Branch found = new Branch(blocks(x, z), far ? yaw(planner.x(e.goal()) + .5 - x, planner.z(e.goal()) + .5 - z) : yaw(e.ox(), e.oz()));
        for (Branch b : branches) if (b.at().distance(found.at()) < 8 * 16) return;
        Hint hint = null;
        for (Hint h : hints) if (h.branch.at().distance(found.at()) < 8 * 16) hint = h;
        if (hint == null) {
            if (hints.size() >= MAX_HINTS) hints.remove(0);
            hints.add(hint = new Hint(found));
        }
        // Tell about it only when it is clearly a trail of its own, and once.
        boolean clear = sinceBlock > AFTER_BLOCK && (e.holes() < 2 || planner.fresh(e.goal(), 7) >= 15) && (broad || planner.slim(e));
        if (away < REPORT || !clear || hint.square) return;
        if (hint.clear++ == 0) hint.since = flown;
    }

    /**
     * Reports what still looks like a trail of its own after we have flown on. The corner of an explored area does too at first,
     * until the rest of it comes into view, and so does the next bend of our own trail.
     */
    private void report(double after) {
        for (Iterator<Hint> i = hints.iterator(); i.hasNext(); ) {
            Hint h = i.next();
            if (h.clear < 2 || flown - h.since < after || branches.size() >= MAX_BRANCHES || sinceBlock <= AFTER_BLOCK) continue;
            double x = h.branch.at().x() / 16, z = h.branch.at().z() / 16;
            boolean told = !broad && grid.count((int) Math.floor(x), (int) Math.floor(z), 8, follow) >= 165;
            for (Branch b : reported) told |= b.at().distance(h.branch.at()) < (turn(b, h.branch) < 60 ? 16 : 8) * 16;
            if (told) { h.clear = NEVER; continue; }
            Stops.Square q = find(x, z, 2, true, s -> false);
            if (q != null && q.mouth() == null) {
                // Where someone stood. Nothing leaves it, or if we didn't see all of it we may look later.
                if (closed(x, z)) i.remove();
                else { h.square = true; h.clear = NEVER; }
                continue;
            }
            i.remove();
            branches.add(h.branch);
            reported.add(h.branch);
            if (reported.size() > 4 * MAX_BRANCHES) reported.poll();
            event(EventType.BRANCH_SAVED, x, z);
        }
    }

    // ---- squares where someone stood ----

    /** Tells about a square near where we flew a while ago. */
    private void lookBack(double x, double z) {
        Stops.Square q = find(x, z, -1, false, this::told);
        if (q == null) return;
        squares.add(q);
        if (squares.size() > 256) squares.poll();
        toldStops.add(blocks(q.midX(), q.midZ()));
        if (toldStops.size() > 256) toldStops.poll();
        event(EventType.STOPPED, q.midX(), q.midZ());
    }

    private boolean told(Stops.Square q) {
        return squares.stream().anyMatch(q::same) || toldStops.stream().anyMatch(p -> q.holds(p.x() / 16, p.z() / 16, 8)) || before.stream().anyMatch(p -> q.holds(p.x() / 16, p.z() / 16, 8));
    }

    /** Is this place in a square that we saw all around, and that nothing leaves? */
    private boolean closed(double x, double z) {
        Stops.Square q = find(x, z, 2, false, s -> false);
        return q != null && q.closed();
    }

    private Stops.Square find(double x, double z, double margin, boolean loose, java.util.function.Predicate<Stops.Square> known) {
        if (broad || usualAcross > 12) return null; // too wide to tell them apart
        return stops.find((int) Math.floor(x), (int) Math.floor(z), kinds(x, z), (int) Math.ceil(usualAcross + 2.5), x, z, margin, loose, known);
    }

    /** What Stops needs to know about the chunks around a place. */
    private java.util.function.IntBinaryOperator kinds(double x, double z) {
        // Our own way through it isn't a trail that leaves it.
        List<double[]> near = new ArrayList<>();
        Vec2 a = null;
        for (Vec2 p : path) {
            if (a != null && a.distance(p) < 400 && Math.hypot(p.x() / 16 - x, p.z() / 16 - z) < 60) near.add(new double[]{a.x() / 16, a.z() / 16, p.x() / 16, p.z() / 16});
            a = p;
        }
        double wide = usualAcross / 2 + 2.5;
        return (cx, cz) -> {
            int c = grid.get(cx, cz);
            if ((c & Grid.KIND) <= Cell.NEW.ordinal()) return c & Grid.KIND;
            if ((c & Grid.VISITED) != 0) return 3;
            for (double[] s : near) if (off(s, cx + .5, cz + .5) < wide) return 3;
            return 2;
        };
    }

    /** From a point to a line between two others. */
    private static double off(double[] s, double x, double z) {
        double dx = s[2] - s[0], dz = s[3] - s[1], t = Math.max(0, Math.min(1, ((x - s[0]) * dx + (z - s[1]) * dz) / Math.max(1e-6, dx * dx + dz * dz)));
        return Math.hypot(s[0] + dx * t - x, s[1] + dz * t - z);
    }

    private static double turn(Branch a, Branch b) { return Math.abs(Math.IEEEremainder(a.heading() - b.heading(), 360)); }

    /** Plans the route along the trail to a cell, and straight on from there. */
    private void head(int goal, double outX, double outZ) {
        int gx = planner.x(goal), gz = planner.z(goal);
        if (outX != 0 || outZ != 0) {
            if (!hasGoal || Math.hypot(gx - goalX, gz - goalZ) > 10) nearGoal = 0;
            if (gx != goalX || gz != goalZ) waiting = false;
            hasGoal = true;
            if (nearGoal > 220 || idle > 800) {
                // It never arrives, however long we hang around.
                for (int dz = -5; dz <= 5; dz++) for (int dx = -5; dx <= 5; dx++) if (planner.trail(planner.at(gx + dx, gz + dz))) grid.flag(gx + dx, gz + dz, Grid.DEAD);
                nearGoal = idle = 0;
            }
            goalX = gx;
            goalZ = gz;
        }
        List<Integer> cells = planner.path(goal);
        int n = cells.size();
        List<double[]> r = new ArrayList<>(n + 8);
        for (int i = 0; i < n; i++) {
            double x = 0, z = 0;
            int w = Math.min(3, Math.min(i, n - 1 - i));
            for (int j = i - w; j <= i + w; j++) { x += planner.x(cells.get(j)) + .5; z += planner.z(cells.get(j)) + .5; }
            r.add(new double[]{x / (2 * w + 1), z / (2 * w + 1)});
        }
        double[] end = r.get(n - 1);
        for (int i = 1; i <= 8 && (outX != 0 || outZ != 0); i++) r.add(new double[]{end[0] + outX * i, end[1] + outZ * i});
        route = r;
    }

    /** The point on the route a distance ahead of us. */
    private double[] along(double x, double z, double ahead) {
        if (route.isEmpty()) return null;
        if (hasGoal) {
            double[] end = route.get(route.size() - 1);
            double dx = x - goalX - .5, dz = z - goalZ - .5;
            if (!waiting && Math.hypot(end[0] - x, end[1] - z) < 3) {
                waiting = true;
                waitSide = dx * (z - pz) - dz * (x - px) >= 0 ? 1 : -1;
            }
            if (waiting) { // nothing arrives, so circle where we can see it when it does
                double a = Math.atan2(dz, dx) + waitSide * ahead / WAIT_RADIUS;
                return new double[]{goalX + .5 + Math.cos(a) * WAIT_RADIUS, goalZ + .5 + Math.sin(a) * WAIT_RADIUS};
            }
        }
        int at = 0;
        double min = Double.MAX_VALUE, length = 0;
        for (int i = 0; i < route.size() && length < 7; i++) {
            double[] p = route.get(i);
            if (i > 0) length += Math.hypot(p[0] - route.get(i - 1)[0], p[1] - route.get(i - 1)[1]);
            double d = Math.hypot(p[0] - x, p[1] - z);
            if (d < min) { min = d; at = i; }
        }
        length = 0;
        while (at + 1 < route.size() && length < ahead) {
            length += Math.hypot(route.get(at + 1)[0] - route.get(at)[0], route.get(at + 1)[1] - route.get(at)[1]);
            at++;
        }
        return route.get(at);
    }

    // ---- searching ----

    private double ringRadius(double turnRate) {
        return Math.max(12, speed / Math.toRadians(0.6 * Math.min(turnRate, 0.9)) / 16);
    }

    private void lose(Options options) {
        hasGoal = false;
        route = List.of();
        if (!confirmed) {
            // What we saw was nothing. Go on where we were, and don't come back for it again and again.
            scraps = Math.hypot(joinX - scrapX, joinZ - scrapZ) < 12 ? scraps + 1 : 1;
            scrapX = joinX;
            scrapZ = joinZ;
            if (scraps > 2) for (int dz = -4; dz <= 4; dz++) for (int dx = -4; dx <= 4; dx++) {
                int x = (int) Math.floor(joinX) + dx, z = (int) Math.floor(joinZ) + dz;
                if ((grid.get(x, z) & Grid.VISITED) == 0) grid.flag(x, z, Grid.DEAD);
            }
            if (branch != null) { takeBranch(); return; }
            if (search != null) { mode = Mode.SEARCH; return; }
        }
        report(0);
        if (areaEnd || sinceArea < 600) {
            Branch b = next(640);
            if (b == null && (order == BranchOrder.NEAREST || branches.isEmpty())) b = nearest(hints.stream().filter(h -> !h.square).map(h -> h.branch).toList(), 640);
            if (b != null) {
                // Nothing else leaves this explored area.
                search = new Search(lastX, lastZ, dirX, dirZ, ringRadius(1.5));
                take(b);
                return;
            }
        }
        // Back at the end after a restart: coming in from anywhere says nothing about where the trail was going.
        if (followed - resumedAt < 320) face(startYaw);
        event(EventType.LOST, lastX, lastZ);
        found = EventType.FOUND_AGAIN;
        branch = null;
        // Only with SPIRAL, the one that searches on afterwards; the others do what they were told to.
        quick = checking != null && options.atEnd() == AtEnd.SPIRAL
                && (atSquare(lastX, lastZ, 15) || checkingSquare && Math.hypot(lastX - checking[0], lastZ - checking[1]) < QUICK_RANGE);
        // Still near where we went to check: the square may be told only now, and losing it again there is no news either.
        if (checking != null && Math.hypot(lastX - checking[0], lastZ - checking[1]) >= QUICK_RANGE) checking = null;
        search = new Search(lastX, lastZ, dirX, dirZ, ringRadius(1.5));
        search.start(Search.Kind.RING);
        mode = Mode.SEARCH;
        ending = options.atEnd();
    }

    private double[] searching(double ahead, double turnRate, boolean fresh, Options options) {
        int side = 1;
        if (search.kind == Search.Kind.RING) {
            int left = 0;
            int r = (int) search.radius;
            for (int d = -r; d <= r; d += 3) for (int s = 5; s <= r; s += 3) {
                // The side is clockwise as x turns towards z.
                if (grid.get((int) (search.x + dirX * d - dirZ * s), (int) (search.z + dirZ * d + dirX * s)) == 0) left++;
                if (grid.get((int) (search.x + dirX * d + dirZ * s), (int) (search.z + dirZ * d - dirX * s)) == 0) left--;
            }
            side = left >= 0 ? 1 : -1;
            if (fresh && search.turned() >= 360 && (search.turned() >= 1080 || known(search) > 0.93)) {
                event(EventType.ENDED, search.x, search.z);
                if (quick && options.atEnd() == AtEnd.SPIRAL) {
                    quick = false;
                    checking = null;
                    // We circled the square, so the unsure spots around it are seen. Saved branches stay.
                    hints.removeIf(h -> h.square && Math.hypot(h.branch.at().x() / 16 - search.x, h.branch.at().z() / 16 - search.z) < search.radius);
                    takeBranch(); // the next one, or here we finish
                    return null;
                }
                end(options);
                if (mode != Mode.SEARCH) return null;
            }
        } else if (options.searchRadius() > 0 && search.reach() > options.searchRadius()) {
            takeBranch();
            return null;
        }
        return search.aim(px, pz, ahead, side, fresh);
    }

    /** Share of the chunks in a circle and close by it that have been received. */
    private double known(Search search) {
        int all = 0, known = 0, r = (int) search.radius + 4;
        for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) {
            if (dx * dx + dz * dz > r * r) continue;
            all++;
            if ((grid.get((int) Math.floor(search.x) + dx, (int) Math.floor(search.z) + dz) & Grid.KIND) != 0) known++;
        }
        return known / (double) all;
    }

    private void end(Options options) {
        ending = options.atEnd();
        switch (options.atEnd()) {
            case SPIRAL -> { search.start(Search.Kind.SPIRAL); mode = Mode.SEARCH; }
            case FIND_NEW_TRAIL -> { search.start(Search.Kind.SWEEP); mode = Mode.SEARCH; }
            case SAVED_BRANCH -> takeBranch();
            case FINISH -> finish();
        }
    }

    private void finish() {
        branch = null;
        if (mode != Mode.DONE) event(EventType.FINISHED, lastX, lastZ);
        search = new Search(px, pz, dirX, dirZ, ringRadius(1.5)); // circle here until told otherwise
        search.start(Search.Kind.SPIRAL);
        mode = Mode.DONE;
    }

    /** Is there a trail in sight we haven't followed? */
    private void seek() {
        boolean ring = search.kind == Search.Kind.RING;
        Planner.Piece best = null;
        for (var p : planner.pieces(ring ? search.x : px, ring ? search.z : pz, 10)) {
            // The rest of an explored area is no trail.
            if (broad ? beside(p) : planner.count(planner.x(p.nearest()), planner.z(p.nearest()), 6) > 100) continue;
            double x = planner.x(p.nearest()) + .5, z = planner.z(p.nearest()) + .5;
            // The circle is for what goes on around here. Further away lies what we flew past before, such as the tip of a corner.
            if (behindHome(x, z) || planner.thin(p) || ring && p.distance() > search.radius + 12) continue;
            // A saved branch can wait until we have looked all around here, and one found later until it is its turn.
            if (ring && branches.stream().anyMatch(b -> at(b, x, z)) || later(x, z)) continue;
            if (best == null || p.distance() < best.distance()) best = p;
        }
        if (best == null) return;
        Stops.Square q = find(planner.x(best.nearest()) + .5, planner.z(best.nearest()) + .5, 2, false, s -> false);
        if (q != null && q.closed()) {
            // Someone stood here and nothing leaves it, so there is nothing to follow.
            for (int z = q.z(); z < q.z() + q.size(); z++) for (int x = q.x(); x < q.x() + q.size(); x++) grid.flag(x, z, Grid.DEAD);
            changed = true;
            return;
        }
        regain(best);
    }

    /** The part of the trail before where we joined it: found while searching, it would lead us the wrong way. */
    private boolean behindHome(double x, double z) {
        if (home == null) return false;
        double dx = x - home[0], dz = z - home[1], along = -(dx * home[2] + dz * home[3]);
        return along > -4 && along < 200 && Math.abs(dx * home[3] - dz * home[2]) < 8 + .3 * Math.max(0, along);
    }

    private static boolean at(Branch b, double x, double z) { return Math.hypot(b.at().x() / 16 - x, b.at().z() / 16 - z) <= 10; }

    /** Goes on along a piece of trail, away from where we lost it. */
    private void regain(Planner.Piece p) {
        double x = planner.x(p.nearest()) + .5, z = planner.z(p.nearest()) + .5, dx = x - lastX, dz = z - lastZ, l = Math.max(1, Math.hypot(dx, dz));
        dx = dx / l + dirX * .5;
        dz = dz / l + dirZ * .5;
        l = Math.max(.01, Math.hypot(dx, dz));
        dirX = dx / l;
        dirZ = dz / l;
        for (Iterator<Branch> i = branches.iterator(); i.hasNext(); ) {
            Branch b = i.next();
            if (!at(b, x, z)) continue;
            i.remove();
            event(EventType.BRANCH_TAKEN, b.at().x() / 16, b.at().z() / 16);
        }
        hints.removeIf(h -> at(h.branch, x, z));
        boolean gap = mode == Mode.FOLLOW;
        join(x, z);
        if (!gap) {
            if (search.kind == Search.Kind.SWEEP) found = EventType.FOUND;
            confirmed = false;
            confirmAt = followed + 64;
        }
    }

    // ---- branches ----

    private void takeBranch() {
        Branch b = next(Double.MAX_VALUE);
        if (b == null) b = nearest(hints.stream().filter(h -> !h.square).map(h -> h.branch).toList(), HINT_RANGE);
        if (b == null) b = nearest(left, Double.MAX_VALUE);
        // What we have seen all of by now needs no visit.
        if (b == null) hints.removeIf(h -> h.square && closed(h.branch.at().x() / 16, h.branch.at().z() / 16));
        if (b == null) b = nearest(hints.stream().filter(h -> h.square).map(h -> h.branch).toList(), Double.MAX_VALUE);
        if (b == null) b = looseEnd();
        if (b == null) finish();
        else take(b);
    }

    /** Trail we saw but never followed and never noticed as a branch, such as an arm of a split that was hard to see. */
    private Branch looseEnd() {
        // Several in a row that led nowhere: enough.
        looseTries = followed - looseAt < 320 ? looseTries + 1 : 0;
        looseAt = followed;
        if (looseTries > 5) return null;
        int[] best = null;
        double min = LOOSE_RANGE;
        for (int[] c : grid.loose(follow)) {
            double x = c[0] + .5, z = c[1] + .5, d = Math.hypot(x - last.x() / 16, z - last.z() / 16);
            if (d >= min || behindHome(x, z) || tried.stream().anyMatch(t -> Math.hypot(t[0] - x, t[1] - z) < 10)) continue;
            min = d;
            best = c;
        }
        if (best == null) return null;
        tried.add(new double[]{best[0] + .5, best[1] + .5});
        if (tried.size() > 64) tried.poll();
        hasBack = false;
        for (int dz = -14; dz <= 14; dz++) for (int dx = -14; dx <= 14; dx++) grid.unflag(best[0] + dx, best[1] + dz, Grid.BACK);
        double[] out = grid.outwards(best[0], best[1], follow);
        return new Branch(blocks(best[0] + .5, best[1] + .5), yaw(out[0], out[1]));
    }

    /** The saved branch whose turn it is, if it is within some blocks. */
    private Branch next(double within) {
        if (order == BranchOrder.OUTWARDS) return outwards(within);
        return nearest(order == BranchOrder.FIRST_FOUND && !branches.isEmpty() ? branches.subList(0, 1) : branches, within);
    }

    /**
     * Bases lie far out, so of trails about as far away the one that leads away from the middle of the world is the better one.
     * Nothing else about a trail can be seen from its first chunks.
     */
    private Branch outwards(double within) {
        Branch best = null;
        double min = Double.MAX_VALUE;
        for (Branch b : branches) {
            double d = b.at().distance(last), out = Math.hypot(b.at().x(), b.at().z()), r = Math.toRadians(b.heading());
            if (d >= within) continue;
            double along = out < 1000 ? 0 : (-Math.sin(r) * b.at().x() + Math.cos(r) * b.at().z()) / out;
            double cost = d + INWARDS * (1 - along) / 2;
            if (cost < min) { min = cost; best = b; }
        }
        return best;
    }

    /** A trail can't be judged where it splits, only after following it for a while. */
    private void judge(Options options) {
        if (!options.leaveZigzags() || mode != Mode.FOLLOW || !confirmed || area || areaEnd || shape.kind() != TrailShape.Kind.ZIGZAG) return;
        Branch better = next(SWAP_RANGE);
        if (better == null) {
            if (!toldShape) event(EventType.ZIGZAG, lastX, lastZ);
            toldShape = true;
            return;
        }
        left.add(new Branch(blocks(lastX, lastZ), yaw(dirX, dirZ)));
        event(EventType.LEFT, lastX, lastZ);
        unended = false;
        // As after losing it, for when nothing is found over there.
        search = new Search(lastX, lastZ, dirX, dirZ, ringRadius(1.5));
        hasGoal = false;
        route = List.of();
        take(better);
    }

    /** Chunks past a place when all around it has been received. */
    private static final double PAST = 11;
    /** Radians between two trails that aren't the same one, and between two directions that are the same. */
    private static final double BESIDE = Math.toRadians(30), ALONG = Math.toRadians(20);
    /** Blocks of our way that we look at again after a restart. */
    private static final double RETRACE = 60 * 16;
    /** Ticks after a restart until the map has told what it knows about the chunks around us. */
    private static final int TOLD = 200;

    /** Looks back at the crossings we passed. Turns back when the way we took there belongs to a trail that only crosses ours. */
    private boolean wrongWay() {
        if (mode != Mode.FOLLOW || areaEnd || restored && ticks < TOLD) return false;
        if (looking != null) {
            if (thinking) return false;
            Crossing.Look look = looking.look();
            looking = null;
            boolean right = look.way() == null && look.sure();
            if (right && straight == null) return false;
            // Turning back for nothing is worse than a circle, so see all of it first.
            if (!right) straight = null;
            circle(lookingX, lookingZ);
            return true;
        }
        for (; looked < trace.size(); looked++) {
            double[] at = trace.get(looked), end = trace.getLast();
            if (Math.hypot(end[0] - at[0], end[1] - at[1]) < PAST) return false;
            List<Junction.Arm> arms = Junction.arms(at[0], at[1], ownWidth, this::kind);
            if (Double.isNaN(at[3])) {
                at[3] = width(at[0], at[1]);
                if (arms.size() == 2 && at[3] < ORDINARY) usualAcross += (at[3] - usualAcross) * .3;
            }
            if (arms.size() == 2 && at[3] < ORDINARY) {
                double share = (arms.get(0).ancient() + arms.get(1).ancient()) / 2;
                ancient = ancient < 0 ? share : ancient + (share - ancient) * .1;
                ownWidth += (Math.max(4, at[3]) - ownWidth) * .1;
                ownAt = at[2];
                int back = looked;
                while (back > 0 && Math.hypot(trace.get(back)[0] - at[0], trace.get(back)[1] - at[1]) < 14) back--;
                double dx = at[0] - trace.get(back)[0], dz = at[1] - trace.get(back)[1], l = Math.hypot(dx, dz);
                clean = l < 14 ? null : new double[]{at[0], at[1], dx / l, dz / l};
            }
            // In an explored area, or on a trail so wide that we fly along its side, there are no crossings to tell apart.
            if (at[2] - ownAt > 100 * 16) { crossing.clear(); crossed = 0; stop = null; continue; }
            if (stop == null) stop = stops(looked);
            if (arms.size() >= 3) {
                crossing.add(at);
                if (arms.size() >= 4) crossed++;
                if (crossing.size() < 24) continue;
            }
            // Where it is no crossing, ours may still go on behind another one.
            double[] stopped = stop;
            stop = null;
            if (stopped != null && crossed < 2 && crossings.stream().noneMatch(c -> Math.hypot(c[0] - stopped[0], c[1] - stopped[1]) < 16) && single(stopped[0], stopped[1], false)) {
                crossing.clear();
                crossed = 0;
                crossings.add(stopped);
                straight = stopped;
                circle(stopped[0], stopped[1]);
                looked++;
                return true;
            }
            if (crossing.isEmpty()) continue;
            double[] middle = crossing.get(crossing.size() / 2);
            int full = crossed;
            crossing.clear();
            crossed = 0;
            // With three ways out it only splits, and that has no wrong way.
            if (full < 2 || crossings.stream().anyMatch(c -> Math.hypot(c[0] - middle[0], c[1] - middle[1]) < 16)) continue;
            crossings.add(middle);
            while (crossings.size() > 64) crossings.poll();
            if (!crossable(middle[0], middle[1], false)) continue;
            looking = ours(middle[0], middle[1], false);
            if (looking == null) continue;
            thinking = true;
            straight = stopped;
            lookingX = middle[0];
            lookingZ = middle[1];
            looked++;
            return false;
        }
        return false;
    }

    private void circle(double x, double z) {
        around = new Search(x, z, dirX, dirZ, Math.max(8, ringRadius(1)));
        around.start(Search.Kind.RING);
        mode = Mode.AROUND; // and keep the goal, for when we go on
    }

    /** The place where our trail stops at one that passes by, which we then took, and the direction of ours, or null. Ours may go on behind it, after a gap. */
    private double[] stops(int i) {
        double[] at = trace.get(i), near = null, far = null, went = null;
        int from = i, mid = i;
        for (; from >= 0 && far == null; from--) {
            double[] t = trace.get(from);
            double d = Math.hypot(t[0] - at[0], t[1] - at[1]);
            // Not a gap in ours: coming from a search we may arrive at a trail from anywhere.
            if (from < i && Math.hypot(t[0] - trace.get(from + 1)[0], t[1] - trace.get(from + 1)[1]) > 16) return null;
            if (d > 10 && near == null) near = t;
            if (d <= 17) mid = from;
            if (d > 24) far = t;
        }
        for (int j = i; j < trace.size() && went == null; j++) if (Math.hypot(trace.get(j)[0] - at[0], trace.get(j)[1] - at[1]) > 10) went = trace.get(j);
        if (far == null || went == null) return null;
        double dx = near[0] - far[0], dz = near[1] - far[1], l = Math.hypot(dx, dz);
        double[] line = {near[0], near[1], dx / l, dz / l};
        // Only when we came straight there.
        if (Math.abs((trace.get(mid)[0] - near[0]) * line[3] - (trace.get(mid)[1] - near[1]) * line[2]) > 1) return null;
        double on = Math.atan2(line[3], line[2]), out = Math.atan2(went[1] - at[1], went[0] - at[0]);
        if (Crossing.between(on, out) < BESIDE || Crossing.between(on, out + Math.PI) < BESIDE) return null;
        // Where the two lines meet.
        double along = ((at[0] - line[0]) * Math.sin(out) - (at[1] - line[1]) * Math.cos(out)) / Math.sin(out - on);
        double x = line[0] + along * line[2], z = line[1] + along * line[3];
        if (Math.hypot(x - at[0], z - at[1]) > 10) return null;
        List<Junction.Arm> arms = Junction.arms(x, z, ownWidth, this::kind);
        return arms.size() < 4 && arms.stream().anyMatch(a -> Crossing.between(a.angle(), out + Math.PI) < ALONG) ? new double[]{x, z, line[2], line[3]} : null;
    }

    /** Where our trail goes on straight ahead after a gap, or null. */
    private Crossing.Way beyond() {
        int in = 0;
        double x = straight[0], z = straight[1], ahead = Math.atan2(straight[3], straight[2]);
        for (double r = 5; r <= 22; r++) {
            Junction.Arm on = null;
            for (Junction.Arm a : Junction.arms(x, z, r, ownWidth, this::kind)) if (Crossing.between(a.angle(), ahead) < ALONG) on = a;
            in = on == null ? 0 : in + 1;
            if (in == 5) return new Crossing.Way(x + Math.cos(on.angle()) * r, z + Math.sin(on.angle()) * r, on.angle());
        }
        return null;
    }

    /** Flies around a crossing until all of it has been seen, and only then says which way is ours. */
    private double[] around(double ahead, boolean fresh) {
        if (returning > 0) {
            // Along our own way through the crossing, so that we come back in the direction we left in.
            boolean first = returning == 2;
            double x = first ? around.x : lastX, z = first ? around.z : lastZ, d = Math.hypot(x - px, z - pz);
            if (first && d < 5) returning = 1;
            if (!first && (d < 3 || (px - lastX) * dirX + (pz - lastZ) * dirZ > 0 && d < 8)) { returning = 0; mode = Mode.FOLLOW; changed = true; }
            return new double[]{x, z};
        }
        double[] aim = around.aim(px, pz, ahead, 1, fresh);
        // Another round when the server lagged and a part of it is still missing.
        if (around.turned() < 330 || around.turned() < 1050 && known(around) < .93) return aim;
        if (looking == null && crossable(around.x, around.z, true)) {
            looking = ours(around.x, around.z, true);
            thinking = looking != null;
        }
        if (thinking) return aim;
        Crossing.Way way = straight == null ? null : beyond();
        if (way == null && looking != null) way = looking.look().way();
        looking = null;
        // Not when we went that way already, and not to where we have been before. Where we just flew out of the
        // crossing doesn't count as that, it may be right beside our way.
        if (way != null && !on(way) && ((grid.get((int) Math.floor(way.x()), (int) Math.floor(way.z())) & Grid.VISITED) == 0 || justAt(way))) turnBack(way);
        else returning = 2;
        return aim;
    }

    /** Is it the way that we were on before we circled? */
    private boolean on(Crossing.Way way) {
        double dx = lastX - way.x(), dz = lastZ - way.z(), c = Math.cos(way.angle()), s = Math.sin(way.angle());
        return dx * c + dz * s > -3 && Math.abs(dx * s - dz * c) < 3;
    }

    /** Were we near it when we flew through the crossing? */
    private boolean justAt(Crossing.Way way) {
        boolean in = false;
        for (double[] t : trace) {
            in |= Math.hypot(t[0] - around.x, t[1] - around.z) < 14;
            if (in && Math.hypot(t[0] - way.x(), t[1] - way.z()) < 11) return true;
        }
        return false;
    }

    /** @param seen we have flown around it, so what we did not see there is not there */
    private boolean crossable(double x, double z, boolean seen) {
        // Two trails that cross make four ways out. A corner has two and a split has three, and neither has a wrong one.
        // Not from closer by: there the tip of a sharp corner looks like one more.
        return single(x, z, seen) && Math.max(Junction.count(x, z, 16, ownWidth, !seen, this::kind), Junction.count(x, z, 20, ownWidth, !seen, this::kind)) >= 4;
    }

    /** Not where someone stood still, in an explored area, or where another part of our own way is close by. */
    private boolean single(double x, double z, boolean seen) {
        if (toldStops.stream().anyMatch(s -> Math.hypot(s.x() / 16 - x, s.z() / 16 - z) < 26)) return false;
        // Two trails along the axes have corners like a square too, so a guess from one corner isn't enough.
        Stops.Square square = find(x, z, 8, !seen, s -> false);
        if (square != null && square.sure()) return false;
        if (grid.count((int) Math.floor(x), (int) Math.floor(z), 8, follow) > 240) return false;
        double[] first = null;
        for (double[] t : trace) {
            if (Math.hypot(t[0] - x, t[1] - z) > 10) continue;
            if (first == null) first = t;
            else if (t[2] - first[2] > 34 * 16) return false;
        }
        return true;
    }

    /** As Planner.width, but also far from where we are. */
    private double width(double x, double z) {
        double min = 99;
        for (int k = 0; k < 8; k++) {
            double dx = Math.cos(k * Math.PI / 8), dz = Math.sin(k * Math.PI / 8), across = 0;
            for (int side = -1; side <= 1; side += 2) {
                double s = .5;
                int c = 2;
                while (s < 16 && (c = kind((int) Math.floor(x + dx * s * side), (int) Math.floor(z + dz * s * side))) >= 2) s += .5;
                across += c == 1 ? s : 99;
            }
            min = Math.min(min, across);
        }
        return min;
    }

    private int kind(int x, int z) {
        int c = grid.get(x, z) & Grid.KIND;
        return c >= 2 && !Planner.isTrail(c, follow) ? 1 : c;
    }

    /** Finds out which way ours goes on from a crossing. Null when we didn't fly through it. */
    private Crossing ours(double x, double z, boolean around) {
        double[] came = null, went = null;
        int near = 0;
        for (int i = 1; i < trace.size(); i++) if (Math.hypot(trace.get(i)[0] - x, trace.get(i)[1] - z) < Math.hypot(trace.get(near)[0] - x, trace.get(near)[1] - z)) near = i;
        for (int i = near; i >= 0 && came == null; i--) if (Math.hypot(trace.get(i)[0] - x, trace.get(i)[1] - z) > 10) came = trace.get(i);
        for (int i = near; i < trace.size() && went == null; i++) if (Math.hypot(trace.get(i)[0] - x, trace.get(i)[1] - z) > 10) went = trace.get(i);
        if (came == null || went == null) return null;
        // Going back nearly the way we came is a sharp corner of our own.
        if (Crossing.between(Math.atan2(came[1] - z, came[0] - x), Math.atan2(went[1] - z, went[0] - x)) < Math.toRadians(45)) return null;
        // The line we flew before the crossing began, when we still are on it. Inside, the other trail pulls us aside.
        double[] line = clean;
        if (line != null) for (int i = near; i >= 0 && line != null; i--) {
            double dx = trace.get(i)[0] - clean[0], dz = trace.get(i)[1] - clean[1], along = dx * clean[2] + dz * clean[3];
            if (along < 0) break;
            if (Math.abs(dx * clean[3] - dz * clean[2]) > 3 + along * .2) line = null;
        }
        // Further back, where the crossing doesn't pull our way aside yet.
        for (int i = trace.indexOf(came); i >= 0 && Math.hypot(trace.get(i)[0] - x, trace.get(i)[1] - z) < 20; i--) came = trace.get(i);
        double[] local = {x, z, Math.atan2(came[1] - z, came[0] - x)};
        double[][] lines = line == null ? new double[][]{local} : new double[][]{local, {line[0], line[1], Math.atan2(-line[3], -line[2])}};
        return new Crossing(x, z, lines, Math.atan2(went[1] - z, went[0] - x), ownWidth, ancient < .1 ? 0 : ancient > .8 ? 1 : -1, around, this::kind);
    }

    private void turnBack(Crossing.Way ours) {
        double x = ours.x(), z = ours.z();
        branches.removeIf(b -> at(b, x, z));
        hints.removeIf(h -> at(h.branch, x, z));
        branches.add(new Branch(blocks(lastX, lastZ), yaw(dirX, dirZ)));
        event(EventType.CORRECTED, x, z);
        // Seen from the other trail, ours was a part of where we came from.
        hasBack = false;
        for (int dz = -24; dz <= 24; dz++) for (int dx = -24; dx <= 24; dx++) grid.unflag((int) Math.floor(x) + dx, (int) Math.floor(z) + dz, Grid.BACK);
        goOn(x, z, yaw(Math.cos(ours.angle()), Math.sin(ours.angle())));
    }

    /** Flies to a place on our own trail and follows it from there. */
    private void goOn(double x, double z, float heading) {
        hasGoal = false;
        route = List.of();
        search = new Search(lastX, lastZ, dirX, dirZ, ringRadius(1.5));
        boolean told = unended;
        unended = false;
        take(new Branch(blocks(x, z), heading));
        events.removeLast(); // it is no side trail
        unended = told;
    }

    /** Is this a saved branch whose turn hasn't come? When we search forever its turn never comes, so then it is as good as any. */
    private boolean later(double x, double z) {
        return order == BranchOrder.FIRST_FOUND && searchRadius > 0 && branches.stream().skip(1).anyMatch(b -> at(b, x, z)) && !at(branches.get(0), x, z);
    }

    private Branch nearest(List<Branch> from, double within) {
        Branch best = null;
        for (Branch b : from) {
            double d = b.at().distance(last);
            if (d < within) { within = d; best = b; }
        }
        return best;
    }

    private void take(Branch b) {
        double bx = b.at().x() / 16, bz = b.at().z() / 16;
        checkingSquare = hints.stream().anyMatch(h -> h.square && h.branch == b) || atSquare(bx, bz, 4);
        checking = new double[]{bx, bz};
        branch = b;
        branchNear = 0;
        branches.remove(b);
        left.remove(b);
        hints.removeIf(h -> h.branch == b);
        shape.reset();
        toldShape = false;
        trace.clear();
        crossing.clear();
        crossed = 0;
        looked = 0;
        clean = null;
        stop = null;
        returning = 0;
        looking = null;
        thinking = false;
        mode = Mode.BRANCH;
        event(EventType.BRANCH_TAKEN, branch.at().x() / 16, branch.at().z() / 16);
    }

    private void arrive(Options options) {
        double x = branch.at().x() / 16, z = branch.at().z() / 16, d = Math.hypot(x - px, z - pz);
        if (d < 12 && branchNear > 2400) { takeBranch(); return; } // nothing arrives there
        if (d > 9 || d > 3 && planner.known((int) Math.floor(x), (int) Math.floor(z), 4) < 0.6) return;
        confirmed = false;
        confirmAt = followed + 64;
        int at = planner.nearest(x, z, 8, false);
        if (at < 0) { if (d < 3) takeBranch(); return; }
        face(branch.heading());
        planner.search(at);
        if (planner.splitBack(at, dirX, dirZ)) back(x, z);
        join(planner.x(at) + .5, planner.z(at) + .5);
    }

    /** Is this place at a square we told about, or at most some chunks outside it? */
    private boolean atSquare(double x, double z, double margin) {
        return squares.stream().anyMatch(q -> q.holds(x, z, margin));
    }

    /** Tiles of 32x32 chunks in memory. */
    int tiles() { return grid.size(); }

    private void forget() {
        grid.trim((int) Math.floor(px), (int) Math.floor(pz), saved());
        while (!uncommitted.isEmpty() && (uncommitted.peek().distance(last) > 2400 || uncommitted.size() > 4000)) grid.follow(List.of(uncommitted.poll()));
    }
}
