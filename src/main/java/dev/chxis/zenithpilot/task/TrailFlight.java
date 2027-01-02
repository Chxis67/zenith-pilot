package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.ChunkKey;
import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.follow.Cell;
import dev.chxis.stashfinder.follow.TrailBrain;
import dev.chxis.zenithpilot.core.Job;
import dev.chxis.zenithpilot.core.WorldMap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/** Follows a trail of old chunks. The map says which chunks are old. */
final class TrailFlight extends Flight {
    /** Which chunks the server has sent and not taken back. */
    interface Loaded { boolean is(int chunkX, int chunkZ); }
    interface Ages { WorldMap.Age of(int chunkX, int chunkZ); }

    /** Furthest chunk the server may send, and how far the map's memory of earlier flights is read. */
    private static final int LOADED = 16, KNOWN = 48;
    /** Answers this far away are forgotten, and given again when the account comes back. */
    private static final int FORGET = 128;
    /** Nobody is watching, so what is saved is searched before giving up, and then the caller goes on with a spiral. */
    private static TrailBrain.Options options(boolean leaveZigzags) {
        return new TrailBrain.Options(TrailBrain.Follow.BOTH, TrailBrain.AtEnd.SAVED_BRANCH, 100, TrailBrain.BranchOrder.OUTWARDS, leaveZigzags);
    }

    /** Points of the remembered path are 64 blocks apart. */
    private static final double GAP_IN_PATH = 400;

    private final Ages ages;
    private final Loaded loaded;
    private final LongSupplier millis;
    private final BooleanSupplier leaveZigzags;
    private final float firstYaw;
    private final boolean sent;
    private final Map<Long, Cell> told = new HashMap<>();
    /** Chunks that are loaded now, so one that arrives again is told again. */
    private final Set<Long> here = new HashSet<>();
    private TrailBrain.Memory memory;
    private TrailBrain brain;
    private TrailBrain.Output output;
    private int ticks, row = -KNOWN;
    private boolean over;

    /** @param memory to go on with, or null for the trail the account is flying along */
    TrailFlight(TrailBrain.Memory memory, float yaw, Ages ages, Loaded loaded, LongSupplier millis, BooleanSupplier leaveZigzags) {
        this.memory = memory;
        sent = memory != null;
        this.firstYaw = yaw;
        this.ages = ages;
        this.loaded = loaded;
        this.millis = millis;
        this.leaveZigzags = leaveZigzags;
    }

    @Override float steer(Vec2 pos) {
        if (over) return Float.NaN;
        try {
            if (brain == null) brain = new TrailBrain(pos, firstYaw, memory);
            chunks((int) Math.floor(pos.x() / 16), (int) Math.floor(pos.z() / 16));
            Vec2 moved = last == null || last.distance(pos) > JUMP ? new Vec2(0, 0) : new Vec2(pos.x() - last.x(), pos.z() - last.z());
            output = brain.tick(millis.getAsLong(), pos, moved, output == null ? firstYaw : output.yaw(), TURN, options(leaveZigzags.getAsBoolean()));
            for (TrailBrain.Event e : output.events()) {
                Kind kind = kind(e.type());
                // Sent to a trail and just arrived: it was never on this one before.
                if (kind == Kind.TRAIL_FOUND_AGAIN && e.followed() == 0) kind = Kind.TRAIL_FOUND;
                event(kind, e.at(), e.followed());
                over |= kind == Kind.TRAIL_FINISHED;
            }
            if (++ticks % 100 == 0 || over) memory = brain.memory();
            return output.yaw();
        } catch (RuntimeException e) {
            // Its state can't be trusted any more, so the last good memory is kept.
            over = true;
            event(Kind.FAILED, pos, 0);
            return Float.NaN;
        }
    }

    private static Kind kind(TrailBrain.EventType type) {
        return switch (type) {
            case FOUND -> Kind.TRAIL_FOUND;
            case FOUND_AGAIN -> Kind.TRAIL_FOUND_AGAIN;
            case LOST -> Kind.TRAIL_LOST;
            case ENDED -> Kind.TRAIL_ENDED;
            case BRANCH_SAVED -> Kind.BRANCH_SAVED;
            case BRANCH_TAKEN -> Kind.BRANCH_TAKEN;
            case FINISHED -> Kind.TRAIL_FINISHED;
            case STOPPED -> Kind.STOP;
            case ZIGZAG -> Kind.ZIGZAG;
            case LEFT -> Kind.ZIGZAG_LEFT;
            case CORRECTED -> Kind.CORRECTED;
        };
    }

    private void chunks(int px, int pz) {
        // One row a tick: the way here, trails seen on earlier flights, and answers that came late.
        for (int dx = -KNOWN; dx <= KNOWN; dx++) tell(px + dx, pz + row);
        if (++row > KNOWN) row = -KNOWN;
        for (int dz = -LOADED; dz <= LOADED; dz++) for (int dx = -LOADED; dx <= LOADED; dx++) {
            int x = px + dx, z = pz + dz;
            long key = ChunkKey.of(x, z);
            if (!loaded.is(x, z)) here.remove(key);
            else if (!here.contains(key)) {
                Cell known = told.get(key);
                if (known == null) known = tell(x, z);
                // Told again when nothing is new, because it shows that the server is sending chunks here.
                else brain.chunk(x, z, known);
                if (known != Cell.UNSEEN) here.add(key);
            }
        }
        if (ticks % 200 == 0) {
            told.keySet().removeIf(k -> far(k, px, pz));
            here.removeIf(k -> far(k, px, pz));
        }
    }

    private Cell tell(int x, int z) {
        Cell cell = switch (ages.of(x, z)) {
            case UNKNOWN -> Cell.UNSEEN;
            case NEW -> Cell.NEW;
            case OLD -> Cell.OLD;
            case OLD_1_12 -> Cell.ANCIENT;
        };
        if (cell != Cell.UNSEEN && told.put(ChunkKey.of(x, z), cell) != cell) brain.chunk(x, z, cell);
        return cell;
    }

    private static boolean far(long key, int px, int pz) {
        return Math.abs(ChunkKey.x(key) - px) > FORGET || Math.abs(ChunkKey.z(key) - pz) > FORGET;
    }

    @Override public synchronized String describe() {
        if (output == null) return "Following a trail: looking for it";
        String doing = switch (output.phase()) {
            case LOOKING -> memory != null && last != null && memory.lastTrail().distance(last) > 200 ? "flying to it" : "looking for it";
            case FOLLOWING -> "on it";
            case CROSSING -> "crossing an explored area";
            case LOST -> "lost, searching close by";
            case SPIRALLING -> "ended, spiralling";
            case SWEEPING -> "looking for a new one";
            case TO_BRANCH -> "flying to a saved branch";
            case FINISHED -> "finished";
        };
        int branches = output.branches().size();
        return "Following a trail: " + doing + (memory == null ? "" : String.format(Locale.ROOT, ", %,d blocks", Math.round(memory.followed())))
                + (branches == 0 ? "" : branches == 1 ? ", 1 branch saved" : ", " + branches + " branches saved");
    }

    @Override synchronized Job job() {
        String doing = output == null ? "Looking for it" : switch (output.phase()) {
            case LOOKING -> memory != null && last != null && memory.lastTrail().distance(last) > 200 ? "Flying to it" : "Looking for it";
            case FOLLOWING -> "Following it";
            case CROSSING -> "Crossing land that is searched already";
            case LOST -> "Lost it, searching close by";
            case SPIRALLING -> "The trail ended, searching around it";
            case SWEEPING -> "Looking for a new trail";
            case TO_BRANCH -> "Flying to a saved split";
            case FINISHED -> "No more trail to follow";
        };
        var branches = output != null ? output.branches() : memory != null ? memory.branches() : List.<TrailBrain.Branch>of();
        double[] splits = new double[2 * branches.size()];
        for (int i = 0; i < branches.size(); i++) {
            splits[2 * i] = branches.get(i).at().x();
            splits[2 * i + 1] = branches.get(i).at().z();
        }
        var trail = new Job.Trail(doing, memory == null ? Double.NaN : memory.followed(), branches.size(), memory == null ? null : new double[]{memory.lastTrail().x(), memory.lastTrail().z()});
        return new Job(Job.Kind.TRAIL, false, null, null, trail, new Job.Shape(null, List.of(), memory == null ? List.of() : pieces(memory.recentPath()), splits));
    }

    /** Where it went from one trail to another there is no trail in between. */
    private static List<double[]> pieces(List<Vec2> path) {
        List<double[]> all = new ArrayList<>();
        for (int from = 0, to = 1; to <= path.size(); to++) {
            if (to < path.size() && path.get(to).distance(path.get(to - 1)) < GAP_IN_PATH) continue;
            double[] piece = new double[2 * (to - from)];
            for (int i = from; i < to; i++) {
                piece[2 * (i - from)] = path.get(i).x();
                piece[2 * (i - from) + 1] = path.get(i).z();
            }
            if (piece.length > 2) all.add(piece);
            from = to;
        }
        return all;
    }

    @Override synchronized List<Vec2> ahead(int points) {
        if (output == null) return List.of();
        List<Vec2> route = output.route();
        return new ArrayList<>(route.subList(0, Math.min(points, route.size())));
    }

    /** It may look for the trail somewhere else then. */
    @Override boolean findsBack() { return false; }

    @Override synchronized void store(SavedTask to) {
        if (brain != null && !over) memory = brain.memory();
        to.trail = !over;
        to.memory = memory;
        to.yaw = firstYaw;
    }

    /**
     * @param phase  null before it is known
     * @param memory null when it looks for the first trail
     * @param sent   someone said where the trail is
     */
    record Now(TrailBrain.Phase phase, TrailBrain.Memory memory, boolean sent, boolean finished) {
        /** The trail was followed to its end, or there never was one. */
        boolean isDone() { return finished || memory == null || phase == TrailBrain.Phase.SPIRALLING || phase == TrailBrain.Phase.SWEEPING || !sent && memory.followed() == 0; }
    }

    synchronized Now now() {
        if (brain != null && !over) memory = brain.memory();
        return new Now(output == null ? null : output.phase(), memory, sent, output != null && output.phase() == TrailBrain.Phase.FINISHED);
    }

    /** Blocks to the closest known part of a saved trail. */
    static double distance(TrailBrain.Memory m, Vec2 from) {
        double d = m.lastTrail().distance(from);
        for (Vec2 p : m.recentPath()) d = Math.min(d, p.distance(from));
        for (var b : m.branches()) d = Math.min(d, b.at().distance(from));
        return d;
    }

    static boolean valid(TrailBrain.Memory m) {
        return m != null && SavedTask.finite(m.lastTrail()) && Float.isFinite(m.heading()) && Double.isFinite(m.followed())
                && m.branches() != null && m.branches().stream().allMatch(b -> b != null && SavedTask.finite(b.at()) && Float.isFinite(b.heading()))
                && m.recentPath() != null && m.recentPath().stream().allMatch(SavedTask::finite)
                && (m.stops() == null || m.stops().stream().allMatch(SavedTask::finite));
    }
}
