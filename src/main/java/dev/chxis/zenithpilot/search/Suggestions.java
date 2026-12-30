package dev.chxis.zenithpilot.search;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import dev.chxis.stashfinder.core.AtomicFile;
import dev.chxis.zenithpilot.core.Leads;
import dev.chxis.zenithpilot.core.Tasks.Answer;
import dev.chxis.zenithpilot.search.Choice.Picked;
import dev.chxis.zenithpilot.search.Squares.Place;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Looks through the map for places worth searching, on a thread of its own that rests most of the time. After the first
 * time only what changed is looked at again. Everyone else only gets the list from the last time.
 */
public final class Suggestions implements Leads {
    private static final Logger LOG = LoggerFactory.getLogger("ZenithPilot");
    private static final List<String> DIMENSIONS = List.of("overworld", "the_nether", "the_end");
    private static final long FIRST = 60_000, EVERY = 5 * 60_000;
    /** It rests this many times as long as it worked, so it takes at most a quarter of one core. */
    private static final int REST = 3;
    private static final int MOST = 400, MOST_HIDDEN = 2000;
    /** Blocks. Closer than this the account is there already, and the list may be a few minutes old. */
    private static final double THERE = 600;
    /** Blocks in the overworld, about three hours of flying, and what that costs. */
    private static final double FAR = 300_000, FAR_POINTS = 15;

    /** A place the owner doesn't want to see again, in chunks. */
    private record Hidden(String dimension, int x, int z) { }

    /** What was found in a square, and the stamps of it and those around it at that time. */
    private record Looked(int stamps, List<Spot> found) { }

    private final Path file;
    private final Squares from;
    private final Map<String, Map<Place, Looked>> looked = new HashMap<>();
    private final Map<String, List<Picked>> picked = new ConcurrentHashMap<>();
    /** Always replaced and never changed, so reading it needs no lock. */
    private volatile List<Hidden> hidden;
    private volatile boolean ready, stopped;
    private final Object resting = new Object();
    private Thread thread;

    /** @param folder this account's own */
    public Suggestions(Path folder, Squares from) {
        this.file = folder.resolve("hidden-suggestions.json");
        this.from = from;
        hidden = load();
    }

    public synchronized void start() {
        if (thread != null) return;
        thread = new Thread(() -> {
            rest(FIRST);
            while (!stopped) {
                try {
                    look(REST);
                } catch (IOException | RuntimeException | OutOfMemoryError e) {
                    LOG.error("Looking for places to search failed, trying again later", e);
                }
                rest(EVERY);
            }
        }, "ZenithPilot suggestions");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /** Never by an interrupt: that can break the reading of a tile, which then looks damaged. */
    public void stop() {
        stopped = true;
        synchronized (resting) {
            resting.notifyAll();
        }
    }

    private void rest(long time) {
        long until = System.nanoTime() + time * 1_000_000;
        synchronized (resting) {
            try {
                for (long left; !stopped && (left = until - System.nanoTime()) > 0; ) resting.wait(left / 1_000_000 + 1);
            } catch (InterruptedException e) {
                stopped = true;
            }
        }
    }

    /** Looks at all that changed, on this thread. @param rest how many times as long as the work to rest in between */
    public void look(int rest) throws IOException {
        long begin = System.nanoTime(), worked = 0;
        int squares = 0;
        for (String dimension : DIMENSIONS) {
            Map<Place, String> stamps = from.stamps(dimension);
            Map<Place, Looked> before = looked.computeIfAbsent(dimension, d -> new HashMap<>());
            before.keySet().retainAll(stamps.keySet());
            Finder finder = null;
            int found = 0;
            for (Place at : stamps.keySet().stream().sorted(Comparator.comparingInt(Place::z).thenComparingInt(Place::x)).toList()) {
                if (stopped) return;
                int now = around(at, stamps);
                Looked last = before.get(at);
                if (last != null && last.stamps() == now) continue;
                long start = System.nanoTime();
                if (finder == null) finder = new Finder(from, dimension);
                before.put(at, new Looked(now, finder.look(at, stamps)));
                found++;
                long took = System.nanoTime() - start;
                worked += took;
                if (rest > 0) rest(1 + took * rest / 1_000_000);
            }
            squares += found;
            if (found == 0 && picked.containsKey(dimension)) continue;
            List<Spot> all = new ArrayList<>();
            for (Looked one : before.values()) all.addAll(one.found());
            picked.put(dimension, Choice.of(all, scale(dimension), MOST));
        }
        if (!ready) LOG.info("Looked through {} squares of the map for places to search in {} s, {} s of it work", squares, (System.nanoTime() - begin) / 1_000_000_000, worked / 1_000_000_000);
        ready = true;
    }

    private static int around(Place at, Map<Place, String> stamps) {
        int all = 1;
        for (int z = -1; z <= 1; z++) for (int x = -1; x <= 1; x++) {
            String stamp = stamps.get(new Place(at.x() + x, at.z() + z));
            all = all * 31 + (stamp == null ? 0 : stamp.hashCode());
        }
        return all;
    }

    private static int scale(String dimension) { return dimension.equals("the_nether") ? 8 : 1; }

    @Override public boolean ready() { return ready; }

    @Override public List<Lead> best(String dimension, double x, double z, int most) {
        String own = dimension.substring(dimension.indexOf(':') + 1);
        record Ranked(Picked picked, double away, double points) { }
        List<Hidden> without = hidden;
        List<Ranked> all = new ArrayList<>();
        for (Picked p : picked.getOrDefault(own, List.of())) {
            Spot s = p.spot();
            double away = Math.hypot(s.x() * 16 + 8 - x, s.z() * 16 + 8 - z); // NaN when the account isn't there
            if (away < THERE || isHidden(without, own, s)) continue;
            all.add(new Ranked(p, away, p.points() - (Double.isNaN(away) ? 0 : FAR_POINTS * Math.min(1, away * scale(own) / FAR))));
        }
        return all.stream().sorted(Comparator.comparingDouble(Ranked::points).reversed()).limit(most).map(r -> lead(own, r.picked(), r.away())).toList();
    }

    private static Lead lead(String dimension, Picked p, double away) {
        Spot s = p.spot();
        float yaw = s.dx() == 0 && s.dz() == 0 ? Float.NaN : (float) Math.toDegrees(Math.atan2(-s.dx(), s.dz()));
        // Not by the distance: a good place stays good when the account flies away from it.
        return new Lead(id(dimension, s), s.isPatch() ? Kind.PATCH : Kind.TRAIL, dimension, s.x() * 16 + 8, s.z() * 16 + 8, yaw, p.points() >= Score.GOOD, away,
            Score.why(s, p.both(), p.row(), scale(dimension)));
    }

    private static String id(String dimension, Spot s) { return dimension + "." + s.x() + "." + s.z(); }

    // What the owner doesn't want to see

    private static boolean isHidden(List<Hidden> hidden, String dimension, Spot s) {
        for (Hidden h : hidden) if (h.dimension().equals(dimension) && Math.hypot(h.x() - s.x(), h.z() - s.z()) <= Choice.SAME) return true;
        return false;
    }

    @Override public int hidden() { return hidden.size(); }

    @Override public synchronized Answer hide(String id) {
        for (var one : picked.entrySet()) for (Picked p : one.getValue()) {
            if (!id(one.getKey(), p.spot()).equals(id)) continue;
            List<Hidden> now = new ArrayList<>(hidden);
            if (!isHidden(now, one.getKey(), p.spot())) now.add(new Hidden(one.getKey(), p.spot().x(), p.spot().z()));
            if (now.size() > MOST_HIDDEN) now.removeFirst();
            return keep(now, "Hidden.");
        }
        return new Answer(false, "That suggestion isn't there any more.");
    }

    @Override public synchronized Answer showHidden() { return keep(List.of(), "All suggestions are shown again."); }

    private Answer keep(List<Hidden> now, String text) {
        hidden = List.copyOf(now);
        try {
            AtomicFile.write(file, new Gson().toJson(hidden));
            return new Answer(true, text);
        } catch (IOException e) {
            LOG.warn("Can't write {}: {}", file.getFileName(), e.toString());
            return new Answer(true, text + " It couldn't be saved, so only until the next restart.");
        }
    }

    private List<Hidden> load() {
        if (!Files.exists(file)) return List.of();
        try {
            Hidden[] all = new Gson().fromJson(Files.readString(file), Hidden[].class);
            List<Hidden> good = new ArrayList<>();
            if (all != null) for (Hidden h : all) if (h != null && h.dimension() != null) good.add(h);
            return List.copyOf(good);
        } catch (IOException | JsonParseException e) {
            LOG.warn("Can't read {}, so nothing is hidden: {}", file.getFileName(), e.toString());
            return List.of();
        }
    }
}
