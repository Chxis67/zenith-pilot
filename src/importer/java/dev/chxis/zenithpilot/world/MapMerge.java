package dev.chxis.zenithpilot.world;

import dev.chxis.stashfinder.follow.Rim;
import dev.chxis.zenithpilot.world.Tile.Key;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Puts imported tiles into the map of an account. ZenithProxy must be stopped, since it keeps tiles in memory. Pictures
 * the account has stay, and of two ages the one found first counts. Nether portals are added to those it knows. It can be stopped and started again.
 */
public final class MapMerge {
    private static final String[] DIMENSIONS = {"overworld", "the_nether", "the_end"};
    /** As in TileStore: looks this many steps apart are one look, and a step is 4 seconds. */
    private static final int SAME = 2, STEP = 4000;
    private static final int SIDE = 8;

    private final MapFolder from, to;
    private final int threads;
    final AtomicLong copied = new AtomicLong(), merged = new AtomicLong(), ours = new AtomicLong();

    MapMerge(Path from, Path to, int threads) {
        this.from = new MapFolder(from);
        this.to = new MapFolder(to);
        this.threads = threads;
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.out.println("Stop ZenithProxy, then give the folder \"map\" of the import or only its portals.txt, the folder with the account's map, and how many threads to use (1)");
            System.exit(1);
        }
        if (Files.isRegularFile(Path.of(args[0]))) {
            try {
                portals(Path.of(args[0]), Path.of(args[1]));
            } catch (IOException e) {
                System.out.println("Stopped: " + e);
                System.exit(1);
            }
            return;
        }
        var merge = new MapMerge(Path.of(args[0]), Path.of(args[1]), args.length > 2 ? Integer.parseInt(args[2]) : 1);
        try {
            merge.run();
        } catch (IOException e) {
            System.out.println("Stopped: " + e);
            System.exit(1);
        }
        System.out.println("Done. New tiles: " + merge.copied + ", tiles put together: " + merge.merged + ", old chunks that turned out to be ours: " + merge.ours);
    }

    void run() throws Exception {
        if (!Files.isDirectory(from.folder.resolve(DIMENSIONS[0]))) throw new IOException("There are no tiles in " + from.folder);
        checkStopped(to.folder);
        Path portals = from.folder.resolve(PortalFile.NAME);
        if (Files.exists(portals)) portals(portals, to.folder);
        for (String dimension : DIMENSIONS) {
            Set<Key> mine = to.keys(dimension, Tile.FIRST), touched = new HashSet<>();
            for (Key key : mine) for (Key up = key; up.level() < Tile.LAST; ) touched.add(up = up.parent());
            MapFolder.each(dimension, List.copyOf(from.keys(dimension, Tile.FIRST)), threads, key -> {
                if (mine.contains(key)) merge(key);
                else copy(key);
            });
            MapFolder.each(dimension + " ages", List.copyOf(mine), threads, this::checkOld);
            for (int level = Tile.FIRST + 1; level <= Tile.LAST; level++) {
                Set<Key> above = new HashSet<>();
                for (Key key : to.keys(dimension, level - 1)) above.add(key.parent());
                MapFolder.each(dimension + " level " + level, new ArrayList<>(above), threads, key -> {
                    if (!touched.contains(key) && from.written(key) != null) copy(key);
                    else to.draw(key);
                });
            }
        }
    }

    private static void checkStopped(Path account) throws IOException {
        if (!Files.isDirectory(account)) throw new IOException("There is no folder " + account);
        try (var files = Files.newDirectoryStream(account, "journal-*.bin")) {
            if (files.iterator().hasNext()) throw new IOException("ZenithProxy is running, or it crashed. Start it if needed, and stop it properly");
        }
    }

    /** Nothing the account knows gets lost, and a portal it saw gone after the other one was found stays gone. */
    static void portals(Path from, Path account) throws IOException {
        checkStopped(account);
        Path file = account.resolve(PortalFile.NAME);
        PortalFile mine = PortalFile.read(file), theirs = PortalFile.read(from);
        for (String d : PortalFile.DIMENSIONS) System.out.print(d + ": " + mine.standing(d) + " portals and " + theirs.standing(d) + " to add, ");
        mine.add(theirs);
        SafeFile.write(file, mine.text().getBytes(StandardCharsets.ISO_8859_1));
        for (String d : PortalFile.DIMENSIONS) System.out.print(d + ": now " + mine.standing(d) + (d.equals("the_end") ? "\n" : ", "));
    }

    private void copy(Key key) throws IOException {
        SafeFile.write(key.in(to.folder), Files.readAllBytes(key.in(from.folder)));
        copied.incrementAndGet();
    }

    private void merge(Key key) throws IOException {
        Tile mine = to.read(key), theirs = from.read(key);
        if (!add(mine, theirs)) return;
        to.write(mine);
        merged.incrementAndGet();
    }

    /** @return whether anything changed */
    static boolean add(Tile mine, Tile theirs) {
        boolean changed = false;
        for (int at = 0; at < mine.ages.length; at++) {
            if (theirs.times[at] == 0) continue;
            int corner = (at >> 5) * SIDE * Tile.SIDE + (at & 31) * SIDE;
            if (isEmpty(mine, corner) && !isEmpty(theirs, corner)) {
                for (int row = 0; row < SIDE; row++) System.arraycopy(theirs.colors, corner + row * Tile.SIDE, mine.colors, corner + row * Tile.SIDE, SIDE);
                changed = true;
            }
            boolean first = mine.times[at] != 0 && mine.times[at] <= theirs.times[at];
            byte age = first ? age(mine, theirs, at) : mine.times[at] == 0 ? theirs.ages[at] : age(theirs, mine, at);
            int time = first ? mine.times[at] : theirs.times[at];
            changed |= age != mine.ages[at] || time != mine.times[at];
            mine.ages[at] = age;
            mine.times[at] = time;
        }
        return changed;
    }

    /** What was seen first counts. A chunk that only looked old later may be one we made ourselves. */
    private static byte age(Tile first, Tile second, int at) {
        if (first.ages[at] != 0) return first.ages[at];
        return second.ages[at] == Tile.OLD && second.times[at] - first.times[at] > SAME ? 0 : second.ages[at];
    }

    private static boolean isEmpty(Tile tile, int corner) {
        for (int z = 0; z < SIDE; z++) for (int x = 0; x < SIDE; x++) if (!MapColors.isNothing(tile.colors[corner + z * Tile.SIDE + x])) return false;
        return true;
    }

    /** Old chunks the account found may be ours after all, now that it's known where we were before. */
    private void checkOld(Key key) throws IOException {
        Tile tile = to.read(key), theirs = from.read(key);
        Map<Key, Tile> near = new HashMap<>();
        for (int z = -1; z <= 1; z++) for (int x = -1; x <= 1; x++) {
            Key next = new Key(key.dimension(), Tile.FIRST, key.x() + x, key.z() + z);
            Tile there = x == 0 && z == 0 ? tile : to.read(next);
            if (there != null) near.put(next, there);
        }
        int changed = 0;
        for (int at = 0; at < tile.ages.length; at++) {
            if (tile.ages[at] != Tile.OLD || theirs != null && theirs.ages[at] != 0) continue;
            int x = key.x() * 32 + (at & 31), z = key.z() * 32 + (at >> 5);
            if (!Rim.isOurs(x, z, (long) tile.times[at] * STEP, (cx, cz) -> found(near, key, cx, cz, Tile.NEW), (cx, cz) -> found(near, key, cx, cz, Tile.OLD | Tile.OURS))) continue;
            tile.ages[at] = Tile.OURS;
            changed++;
        }
        if (changed == 0) return;
        to.write(tile);
        ours.addAndGet(changed);
    }

    private static long found(Map<Key, Tile> near, Key key, int x, int z, int ages) {
        Tile tile = near.get(new Key(key.dimension(), Tile.FIRST, x >> 5, z >> 5));
        int at = (z & 31) * 32 + (x & 31);
        return tile == null || (tile.ages[at] & ages) == 0 ? Long.MAX_VALUE : (long) tile.times[at] * STEP;
    }
}
