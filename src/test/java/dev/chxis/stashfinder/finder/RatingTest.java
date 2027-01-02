package dev.chxis.stashfinder.finder;

import dev.chxis.stashfinder.core.StashHit;
import dev.chxis.stashfinder.core.StashHit.Kind;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Made-up chunks. A chunk here is a list of blocks with amounts, and block entities with amounts. */
class RatingTest {
    /** What Discord hears about at first, see Config. */
    private static final int START = new dev.chxis.zenithpilot.Config().finds.discordFrom;
    private static final List<String> BLOCKS = new ArrayList<>(List.of("air"));
    static {
        Set<String> names = new TreeSet<>(Structure.MARKER_BLOCKS);
        for (Sign s : Sign.values()) names.addAll(s.blocks);
        BLOCKS.addAll(names);
    }

    private final List<StashHit> hits = new ArrayList<>();
    private final ChunkFinder finder = new ChunkFinder(BLOCKS.size(), BLOCKS::get, new ChunkFinder.Memory() {
        @Override public List<String> lines(String name) { return List.of(); }
        @Override public void add(String name, String line) { }
    }, hits::add, s -> { });

    /** @param things "beacon 2, CHEST 30, CHEST/2 8": blocks, block entities, and halves of double chests */
    private void chunk(int x, int z, String things) {
        int[] states = new int[4096];
        List<ChunkFinder.Box> boxes = new ArrayList<>();
        int at = 0;
        for (String thing : things.isEmpty() ? new String[0] : things.split(", ")) {
            String name = thing.split(" ")[0];
            int n = Integer.parseInt(thing.split(" ")[1]);
            if (Character.isUpperCase(name.charAt(0))) {
                for (int i = 0; i < n; i++) boxes.add(new ChunkFinder.Box(name.replace("/2", ""), x * 16 + i % 16, -20 + i / 256, z * 16 + i / 16 % 16, name.endsWith("/2")));
                continue;
            }
            assertTrue(BLOCKS.contains(name), name);
            for (int i = 0; i < n; i++) states[at++] = BLOCKS.indexOf(name);
        }
        finder.add("example.org", "minecraft:overworld", finder.scan(new ChunkFinder.Blocks() {
            @Override public int x() { return x; }
            @Override public int z() { return z; }
            @Override public List<ChunkFinder.Box> containers() { return boxes; }
            @Override public int sections() { return 1; }
            @Override public int bottom(int section) { return -32; }
            @Override public int[] palette(int section) { return null; }
            @Override public int state(int section, int bx, int y, int bz) { return states[y * 256 + bz * 16 + bx]; }
        }), 0);
    }

    /** One chunk with these things, and empty ones around it. */
    private StashHit only(String things) {
        List<StashHit> all = all(things);
        assertEquals(1, all.size(), things + ": " + all);
        return all.getFirst();
    }

    private List<StashHit> all(String... chunks) {
        for (int x = -3; x < chunks.length + 3; x++) for (int z = -3; z <= 3; z++) chunk(x, z, z == 0 && x >= 0 && x < chunks.length ? chunks[x] : "");
        finder.report(0, true);
        List<StashHit> all = List.copyOf(hits);
        hits.clear();
        // Somewhere else, so the next ones are new.
        finder.add("other", "minecraft:overworld", finder.scan(new ChunkFinder.Blocks() {
            @Override public int x() { return 0; }
            @Override public int z() { return 0; }
            @Override public List<ChunkFinder.Box> containers() { return List.of(); }
            @Override public int sections() { return 0; }
            @Override public int bottom(int section) { return 0; }
            @Override public int[] palette(int section) { return null; }
            @Override public int state(int section, int x, int y, int z) { return 0; }
        }), 0);
        return all;
    }

    private void is(Kind kind, int score, String things) {
        StashHit h = only(things);
        assertEquals(kind + " " + score, h.kind() + " " + h.score(), things + ": " + h.reasons());
        assertTrue(h.reasons().getLast().startsWith("Score " + score + " of 100 (enough "), h.reasons().toString());
    }

    @Test void storage() {
        is(Kind.STASH, 50, "CHEST 24");
        is(Kind.STASH, 70, "CHEST 24, SHULKER_BOX 1");
        is(Kind.STASH, 60, "CHEST/2 24");
        is(Kind.STASH, 70, "CHEST/2 48");
        is(Kind.STASH, 90, "CHEST/2 72");
        is(Kind.STASH, 100, "CHEST/2 100, SHULKER_BOX 20");
        // Hoppers and comparators sort things, and say nothing about a farm.
        is(Kind.STASH, 50, "CHEST 30, hopper 100, comparator 40");
        is(Kind.STASH, 60, "CHEST 30, enchanting_table 1");
    }

    @Test void bases() {
        is(Kind.BASE, 60, "CHEST 24, enchanting_table 1, quartz_block 100");
        is(Kind.BASE, 90, "CHEST 100, beacon 1, farmland 300");
        is(Kind.BASE, 60, "enchanting_table 1, CHEST 8");
        is(Kind.BASE, 80, "enchanting_table 2, cherry_planks 64, ENDER_CHEST 1");
        is(Kind.BASE, 40, "white_concrete 130, CHEST 10");
    }

    @Test void farms() {
        is(Kind.FARM, 50, "observer 24");
        is(Kind.FARM, 80, "observer 50, piston 40");
        is(Kind.FARM, 30, "farmland 250");
        is(Kind.FARM, 60, "farmland 700");
        is(Kind.FARM, 60, "CHEST 30, slime_block 40");
        // With a lot of storage, or shulker boxes, that is what counts.
        is(Kind.STASH, 90, "CHEST 80, slime_block 40");
        is(Kind.STASH, 80, "CHEST 30, SHULKER_BOX 2, slime_block 40");
    }

    @Test void ruins() {
        is(Kind.RUIN, 50, "enchanting_table 1");
        is(Kind.RUIN, 70, "anvil 2, warped_planks 128");
        // A few chests next to it may be all there is, and may be natural.
        is(Kind.BUILT, 50, "enchanting_table 1, CHEST 2");
        // The next chunks haven't arrived, and the chests may be in them.
        chunk(0, 0, "enchanting_table 1");
        finder.report(0, true);
        assertEquals(Kind.BUILT, hits.getFirst().kind());
    }

    @Test void somethingBuilt() {
        is(Kind.BUILT, 30, "white_concrete 120");
        is(Kind.BUILT, 60, "white_concrete 300");
        is(Kind.BUILT, 50, "beacon 1");
        is(Kind.BUILT, 30, "hopper 60");
    }

    /** The most containers that each structure has, its blocks, and as many other blocks as the table in Sign allows. */
    private static String natural(Structure s, boolean signs) {
        StringJoiner all = new StringJoiner(", ");
        for (String[] group : s.groups) all.add(group[0] + " 20");
        int[] amounts = {s.chests, s.barrels, s.hoppers, s.dispensers, s.enderChests};
        String[] types = {"CHEST", "BARREL", "HOPPER", "DISPENSER", "ENDER_CHEST"};
        for (int i = 0; i < types.length; i++) if (amounts[i] > 0) all.add(types[i] + " " + amounts[i]);
        if (signs) for (Sign sign : Sign.values()) {
            int n = sign.natural(new int[Sign.COUNT]);
            if (n > 0) all.add(sign.blocks.getFirst() + " " + n);
        }
        if (signs) all.add("farmland 160");
        return all.toString();
    }

    @Test void naturalStructuresAreNothing() {
        for (Structure s : Structure.values()) assertEquals(List.of(), all(natural(s, false)), s.label);
        assertEquals(List.of(), all("spawner 1, mossy_cobblestone 30, cobblestone 40, CHEST 2"));
        // Shipwrecks, outposts and the like.
        assertEquals(List.of(), all("CHEST 3", "CHEST 3", "cobblestone 90, CHEST 1"));
        // All that the table allows, in a structure that has none of it.
        assertEquals(List.of(), all(natural(Structure.DUNGEON, true)));
    }

    @Test void twoStructuresTogetherAreNotForDiscord() {
        int noted = 0;
        for (Structure a : Structure.values()) for (Structure b : Structure.values()) {
            for (StashHit h : all(natural(a, false), natural(b, false))) {
                noted++;
                // Two that are both as full as any ever seen can count as big, and big ones always ping. Then the reasons name them.
                if (h.big()) assertTrue(h.score() <= 60 && h.structure() != null, a + " and " + b + ": " + h.score() + " " + h.reasons());
                else assertTrue(h.score() < START, a + " and " + b + ": " + h.score() + " " + h.reasons());
            }
        }
        assertTrue(noted > 0);
        for (Sign sign : Sign.values()) {
            int n = sign.natural(new int[Sign.COUNT]);
            for (StashHit h : all("spawner 1, mossy_cobblestone 30, cobblestone 40, " + sign.blocks.getFirst() + " " + Math.max(1, n), sign.blocks.getFirst() + " " + Math.max(1, n))) {
                assertTrue(n == 0 || h.score() < START && !h.big(), sign + ": " + h.score() + " " + h.reasons());
            }
        }
    }

    @Test void aLittleMoreThanAStructureHasIsUnsure() {
        StashHit h = only(natural(Structure.STRONGHOLD, false) + ", CHEST 16");
        assertTrue(h.unsure() && h.structure().equals("stronghold"), h.toString());
        assertEquals(20, h.score());
        // Without the blocks that tell for certain, it isn't treated as one.
        is(Kind.STASH, 40, "stone_bricks 50, cracked_stone_bricks 50, iron_bars 20, CHEST 24");
        // Players left something in it.
        is(Kind.STASH, 60, natural(Structure.STRONGHOLD, false) + ", SHULKER_BOX 2, CHEST 12");
        h = only(natural(Structure.STRONGHOLD, false) + ", beacon 1");
        assertEquals("stronghold", h.structure());
        assertEquals(40, h.score());
    }

    /** What pinged before there were scores has to ping. */
    @Test void bigOnesAlwaysReachDiscord() {
        Random random = new Random(5);
        List<String> things = new ArrayList<>(List.of("CHEST", "CHEST/2", "BARREL", "SHULKER_BOX", "ENDER_CHEST"));
        for (Sign s : Sign.values()) things.add(s.blocks.getFirst());
        int big = 0;
        for (int i = 0; i < 1500; i++) {
            Map<String, Integer> all = new LinkedHashMap<>();
            if (i % 3 > 0) for (String one : natural(Structure.values()[random.nextInt(Structure.values().length)], false).split(", ")) all.put(one.split(" ")[0], Integer.parseInt(one.split(" ")[1]));
            for (int n = random.nextInt(4) + 1; n > 0; n--) all.merge(things.get(random.nextInt(things.size())), 1 + (int) Math.pow(500, random.nextDouble()), Integer::sum);
            StringJoiner text = new StringJoiner(", ");
            all.forEach((name, n) -> text.add(name + " " + n));
            for (StashHit h : all(text.toString())) if (h.big() && !h.unsure()) {
                big++;
                assertTrue(h.score() >= START, h.score() + " for " + text + ": " + h.reasons());
            }
        }
        assertTrue(big > 200, "only " + big);
    }
}
