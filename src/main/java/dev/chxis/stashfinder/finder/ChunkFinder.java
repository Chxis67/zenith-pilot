package dev.chxis.stashfinder.finder;

import dev.chxis.stashfinder.core.StashHit;
import dev.chxis.stashfinder.finder.Storage.Container;
import dev.chxis.stashfinder.finder.Structure.Heights;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.stream.Collectors;

/**
 * The way into this package for Zenith Pilot, doing what FinderPart does in Chxis Tools, with its usual limits.
 * {@link #scan} may run on any thread, the rest on one.
 */
public final class ChunkFinder {
    /** One chunk as the server sent it. */
    public interface Blocks {
        int x();
        int z();
        List<Box> containers();
        int sections();
        /** Lowest Y of a section. */
        int bottom(int section);
        /** The block states that may be in a section, or null when any may. */
        int[] palette(int section);
        int state(int section, int x, int y, int z);
    }

    /** @param type name of the block entity, e.g. "TRAPPED_CHEST"
     *  @param half whether it is one half of a double chest */
    public record Box(String type, int x, int y, int z, boolean half) { }

    /** What is worth remembering about a chunk. */
    public static final class Scanned {
        private final int x, z;
        private final List<Container> containers = new ArrayList<>();
        private final Map<String, Heights> markers = new HashMap<>();
        private final int[] amounts = new int[Sign.COUNT];
        private final BaseTracker.Spot[] spots = new BaseTracker.Spot[Sign.COUNT];

        private Scanned(int x, int z) { this.x = x; this.z = z; }

        public int x() { return x; }
        public int z() { return z; }
        /** Nothing in it that could belong to a stash or a base. */
        public boolean isEmpty() { return containers.isEmpty() && Arrays.stream(amounts).allMatch(n -> n == 0); }
    }

    /** Remembers the places that were reported, so a restart doesn't report them again. */
    public interface Memory {
        List<String> lines(String name);
        void add(String name, String line);
    }

    private static final Limits LIMITS = new Limits(Map.of(Storage.Group.CHESTS, 24, Storage.Group.SHULKERS, 5, Storage.Group.ENDER_CHESTS, 5), 2);
    private static final Map<Sign.Group, Integer> BASE_LIMITS = Map.of(Sign.Group.VALUABLES, 2, Sign.Group.REDSTONE, 24, Sign.Group.BUILT, 64, Sign.Group.FARMLAND, 200);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** By block state. */
    private final String[] markers;
    private final Sign[] signs;
    private final Memory memory;
    private final Consumer<StashHit> found;
    private final Consumer<String> skipped;
    private StashTracker stashes;
    private BaseTracker bases;
    private String server, dimension;

    /**
     * @param states how many block states there are
     * @param name   the block of a state without "minecraft:", or null
     */
    public ChunkFinder(int states, IntFunction<String> name, Memory memory, Consumer<StashHit> found, Consumer<String> skipped) {
        this.memory = memory;
        this.found = found;
        this.skipped = skipped;
        Map<String, Sign> signNames = new HashMap<>();
        for (Sign s : Sign.values()) for (String block : s.blocks) signNames.put(block, s);
        markers = new String[states];
        signs = new Sign[states];
        for (int i = 0; i < states; i++) {
            String block = name.apply(i);
            if (block == null) continue;
            if (Structure.MARKER_BLOCKS.contains(block)) markers[i] = block;
            signs[i] = signNames.get(block);
        }
    }

    public Scanned scan(Blocks chunk) {
        Scanned s = new Scanned(chunk.x(), chunk.z());
        for (Box b : chunk.containers()) {
            Storage type = storage(b.type);
            if (type != null) s.containers.add(new Container(type, b.x, b.y, b.z, b.half));
        }
        for (int i = 0; i < chunk.sections(); i++) {
            int[] palette = chunk.palette(i);
            int bottom = chunk.bottom(i);
            Heights heights = new Heights(bottom, bottom + 15);
            boolean count = palette == null;
            // Most sections are ruled out by their list of block types. The rest are counted block by block.
            if (palette != null) for (int state : palette) {
                mark(s, state, heights);
                count |= state >= 0 && state < signs.length && signs[state] != null;
            }
            if (!count) continue;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                int state = chunk.state(i, x, y, z);
                if (palette == null) mark(s, state, heights);
                Sign sign = state < 0 || state >= signs.length ? null : signs[state];
                if (sign == null) continue;
                int n = sign.ordinal();
                s.amounts[n]++;
                if (s.spots[n] == null) s.spots[n] = new BaseTracker.Spot(chunk.x() * 16 + x, bottom + y, chunk.z() * 16 + z);
            }
        }
        return s;
    }

    private void mark(Scanned s, int state, Heights heights) {
        String name = state < 0 || state >= markers.length ? null : markers[state];
        if (name != null) s.markers.merge(name, heights, Heights::merge);
    }

    private static Storage storage(String type) {
        return switch (type) {
            case "CHEST" -> Storage.CHEST;
            case "TRAPPED_CHEST" -> Storage.TRAPPED_CHEST;
            case "BARREL" -> Storage.BARREL;
            case "SHULKER_BOX" -> Storage.SHULKER;
            case "ENDER_CHEST" -> Storage.ENDER_CHEST;
            case "HOPPER" -> Storage.HOPPER;
            case "DISPENSER", "DROPPER" -> Storage.DISPENSER;
            default -> null;
        };
    }

    /** @param now milliseconds, only compared with each other */
    public void add(String server, String dimension, Scanned s, long now) {
        if (!server.equals(this.server) || !dimension.equals(this.dimension)) {
            report(now, true);
            this.server = server;
            this.dimension = dimension;
            String name = (server + " " + dimension).replaceAll("[^A-Za-z0-9._-]+", "_");
            stashes = new StashTracker(load("reported-" + name), p -> memory.add("reported-" + name, p.toLine()), LIMITS);
            stashes.setUnsure(load("reported-unsure-" + name), p -> memory.add("reported-unsure-" + name, p.toLine()));
            bases = new BaseTracker(load("reported-bases-" + name), p -> memory.add("reported-bases-" + name, p.toLine()), BASE_LIMITS, LIMITS.radius(), stashes);
        }
        bases.addChunk(s.x, s.z, s.amounts, s.spots, now);
        stashes.addChunk(s.x, s.z, s.containers, now);
        stashes.setMarkers(s.x, s.z, s.markers);
    }

    private List<ReportedPlace> load(String name) { return ReportedPlace.parse(memory.lines(name)); }

    /** Tells about the places that have settled, or all of them when flushing. */
    public void report(long now, boolean flush) {
        if (stashes == null) return;
        for (StashTracker.Find f : stashes.poll(now, flush, this::skip)) {
            Rating r = Rating.of(f, bases.near(f.place()), BASE_LIMITS);
            found.accept(new StashHit(r.kind(), f.big(), !f.verdict().sure(), r.score(), Instant.now(), server, dimension, f.x(), f.y(), f.z(),
                    f.counts(), r.with(f.verdict().reasons()), f.verdict().structure()));
        }
        // After the stashes, so a base there isn't reported as well.
        for (BaseTracker.Find f : bases.poll(now, flush)) {
            String structure = stashes.structure(f.place());
            Rating r = Rating.of(f, stashes.near(f.place()), structure, stashes.sawAround(f.place()), BASE_LIMITS);
            found.accept(new StashHit(r.kind(), f.big(), false, r.score(), Instant.now(), server, dimension, f.x(), f.y(), f.z(), f.counts(), r.with(f.reasons()), structure));
        }
    }

    private void skip(StashTracker.Find f) {
        skipped.accept("Skipped " + Storage.describe(f.counts()) + ": " + String.join("; ", f.verdict().reasons()));
    }

    /** What is in these chunks together, as "chests: 30, beacons: 1". Blocks that nature can have as many of are left out. */
    public static String total(Collection<Scanned> chunks) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Storage type : Storage.values()) {
            int n = (int) chunks.stream().flatMap(s -> s.containers.stream()).filter(c -> c.type() == type).count();
            if (n > 0) counts.put(type.label, n);
        }
        int[] amounts = new int[Sign.COUNT];
        for (Scanned s : chunks) for (int i = 0; i < amounts.length; i++) amounts[i] += s.amounts[i];
        for (Sign s : Sign.values()) if (amounts[s.ordinal()] > s.natural(amounts)) counts.put(s.label, amounts[s.ordinal()]);
        return Storage.describe(counts);
    }

    /** e.g. "chests: 30, shulker boxes: 5" */
    public static String counts(StashHit hit) { return Storage.describe(hit.counts()); }

    /** For the readable log. */
    public static String text(StashHit hit, ZoneId zone) {
        return TIME.format(hit.time().atZone(zone)) + "  " + hit.dimension() + "  X " + hit.x() + ", Y " + hit.y() + ", Z " + hit.z() + "\n"
                + (hit.otherSide() == null ? "" : "  " + hit.otherSide() + "\n")
                + "  " + Character.toUpperCase(hit.kind().label.charAt(0)) + hit.kind().label.substring(1) + (hit.unsure() ? " (maybe, probably natural)" : hit.big() ? " (big)" : "") + "\n"
                + "  Found: " + counts(hit) + "\n"
                + "  Why:\n" + hit.reasons().stream().map(r -> "    - " + r + "\n").collect(Collectors.joining())
                + "  Possible structure: " + (hit.structure() == null ? "none" : hit.structure()) + "\n\n";
    }
}
