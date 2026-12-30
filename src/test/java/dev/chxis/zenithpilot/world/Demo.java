package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.core.Course;
import dev.chxis.zenithpilot.core.Finds;
import dev.chxis.zenithpilot.core.Item;
import dev.chxis.zenithpilot.core.Pilot;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.Tasks;
import dev.chxis.zenithpilot.core.WorldMap.Age;
import dev.chxis.zenithpilot.search.Suggestions;
import dev.chxis.zenithpilot.web.WebSettings;
import dev.chxis.zenithpilot.web.WebSite;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;

/** The website with a made-up world and a pilot that only pretends. Takes an empty folder, or one with a map in it. */
public final class Demo {
    private static final int LANE = 640, RINGS = 6;
    private static final double SPEED = 34;

    private static double height(double x, double z) {
        return 14 * Math.sin(x / 310) * Math.cos(z / 270) + 9 * Math.sin((x + 2 * z) / 170) + 4 * Math.sin(x / 47) * Math.sin(z / 53) + 1.5 * Math.sin(x / 11 + z / 17);
    }

    static byte[] ground(int cx, int cz) {
        byte[] colors = new byte[64];
        for (int i = 0; i < 64; i++) {
            double x = cx * 16 + i % 8 * 2, z = cz * 16 + i / 8 * 2, h = height(x, z);
            int color = h < -4 ? 12 : h < -2.5 ? 2 : h < 6 ? 1 : h < 13 ? 7 : h < 18 ? 11 : 8;
            double slope = Math.floor(h) - Math.floor(height(x, z - 1));
            int shade = color == 12 ? h < -12 ? 0 : h < -7 ? 1 : 2 : slope > 0 ? 2 : slope < 0 ? 0 : 1;
            // Trees, flowers and bumps, so the size on disk isn't better than for real ground.
            int noise = (int) ((cx * 64L + i) * 0x9E3779B9L + cz * 0x85EBCA6BL >> 7 & 1023);
            if (color != 12 && noise < 300) shade = noise % 3;
            if ((color == 1 || color == 7) && noise % 11 < 3) color = noise % 2 == 0 ? 7 : 1;
            colors[i] = (byte) (color << 2 | shade);
        }
        return colors;
    }

    static Age age(int cx, int cz) {
        if (Math.abs(cz - 40 - 12 * Math.sin(cx / 40.0)) < 3.5) return Age.OLD;
        if (cx > 60 && Math.hypot(cx - 90, cz + 60) < 26) return Age.OLD_1_12;
        return Age.NEW;
    }

    /** A square spiral, by the distance flown. */
    private static double[] at(double far) {
        double x = 0, z = 0;
        for (int leg = 0; ; leg++) {
            double length = (leg / 2 + 1) * LANE, now = Math.min(far, length);
            switch (leg % 4) {
                case 0 -> x += now;
                case 1 -> z += now;
                case 2 -> x -= now;
                default -> z -= now;
            }
            far -= length;
            if (far <= 0) return new double[]{x, z, new double[]{-90, 0, 90, 180}[leg % 4]};
        }
    }

    /** Another flight further out, with trails and a busy place, so there is something to suggest. In chunks. */
    private static void further(TileStore tiles, long time) {
        for (int x = 4000; x < 4500; x++) for (int z = 1390; z <= 1410; z++) further(tiles, x, z, time);
        for (int z = 1411; z < 1900; z++) for (int x = 4480; x < 4500; x++) further(tiles, x, z, time);
        for (int x = 4470; x < 4530; x++) for (int z = 1900; z < 1950; z++) further(tiles, x, z, time);
    }

    private static void further(TileStore tiles, int x, int z, long time) {
        boolean along = Math.abs(z - 1400) < 3 && x < 4300, across = Math.abs(x - 4100 - (z - 1400)) < 4 || Math.abs(z - 1650 - (x - 4490) / 3) < 3;
        boolean busy = Math.hypot(x - 4510, z - 1930) < 32, out = Math.abs(x - 4300 + (z - 1400) / 2.0) < 3 && z < 1400;
        tiles.put("overworld", x, z, ground(x, z), along || across || out || busy ? Age.OLD : Age.NEW, time);
        if (tiles.crowded()) tiles.save();
    }

    private static void make(Path mapFolder, double flown, long begin) throws Exception {
        TileStore tiles = new TileStore(mapFolder, 1L << 40, 160);
        Route route = new Route(mapFolder.resolve("overworld").resolve("route.bin"));
        Set<Long> seen = new HashSet<>();
        for (double far = 0; far < flown; far += 16) {
            double[] p = at(far);
            route.at(p[0], p[1], begin - (long) ((flown - far) / SPEED * 1000));
            int cx = (int) Math.floor(p[0] / 16), cz = (int) Math.floor(p[1] / 16);
            for (int x = cx - 8; x <= cx + 8; x++) for (int z = cz - 8; z <= cz + 8; z++) {
                if (!seen.add((long) x << 32 | z & 0xffffffffL)) continue;
                tiles.put("overworld", x, z, ground(x, z), age(x, z), begin - (long) ((flown - far) / SPEED * 1000));
                if (tiles.crowded()) tiles.save();
            }
        }
        further(tiles, begin);
        tiles.save();
        route.save(true);
        System.out.println(seen.size() + " chunks, " + tiles.size() + " bytes on disk, made in " + (System.currentTimeMillis() - begin) + " ms");
    }

    public static void main(String[] args) throws Exception {
        Path folder = Path.of(args[0]);
        int port = Integer.parseInt(args[1]);
        String mode = args.length > 2 ? args[2] : "flying";
        Path mapFolder = folder.resolve("map");
        double flown = RINGS * RINGS * 4.0 * LANE;
        long begin = System.currentTimeMillis();

        if (!Files.isDirectory(mapFolder)) make(mapFolder, flown, begin);

        boolean[] now = {mode.equals("paused"), !mode.equals("offline")};
        PilotState[] state = {null};
        Runnable look = () -> {
            double[] p = at(flown + (System.currentTimeMillis() - begin) / 1000.0 * SPEED);
            boolean queue = mode.equals("queue");
            state[0] = new PilotState("DemoPilot", now[1] && !queue, queue, queue ? 214 : 0, false, now[1], now[0], "overworld", p[0], 212 + 9 * Math.sin(System.currentTimeMillis() / 4000.0), p[1],
                (float) p[2], SPEED + Math.sin(System.currentTimeMillis() / 3000.0), 20, 18, 7, 361, 212, 2, queue ? "Waiting in the queue" : now[0] ? "Paused, circling in the air" : "Spiral, lane 25, gap 40",
                mode.equals("paused") ? "Few rockets left. It lands at 16." : null);
        };
        look.run();
        List<Finds.Find> finds = List.of(
            new Finds.Find(begin - 7_200_000, "overworld", 1400, 64, 640, "Stash", "38 shulker boxes and 12 chests close together", true),
            new Finds.Find(begin - 3_600_000, "overworld", -880, 71, -320, "Small stash", "6 double chests", false),
            new Finds.Find(begin - 600_000, "overworld", 1450, 70, -950, "Base", "Beacon, 4 beds and 20 furnaces", true));
        SavedWorldMap map = new SavedWorldMap(mapFolder, 10_000, () -> state[0], () -> plan(flown, begin), () -> finds);
        map.start();
        Files.write(folder.resolve("discord.png"), map.picture("overworld", 0, 0, 6000, 900));

        Pilot pilot = new Pilot() {
            @Override public void follow(Course course) { }
            @Override public Course course() { return null; }
            @Override public void pause(boolean paused) { }
            @Override public boolean paused() { return now[0]; }
            @Override public void flyAbove(int y) { }
            @Override public List<Item> items() {
                return List.of(new Item(5, "netherite_helmet", 1, 300, 407), new Item(6, "netherite_chestplate", 1, 560, 592), new Item(7, "netherite_leggings", 1, 55, 555),
                    new Item(8, "netherite_boots", 1, 481, 481), new Item(9, "elytra", 1, 432, 432), new Item(10, "elytra", 1, 253, 432), new Item(11, "elytra", 1, 17, 432),
                    new Item(12, "firework_rocket", 64, 0, 0), new Item(13, "firework_rocket", 64, 0, 0), new Item(20, "light_blue_shulker_box", 1, 0, 0), new Item(21, "shulker_box", 1, 0, 0),
                    new Item(22, "ender_chest", 12, 0, 0), new Item(24, "obsidian", 64, 0, 0), new Item(30, "experience_bottle", 40, 0, 0), new Item(36, "diamond_sword", 1, 1200, 1561),
                    new Item(37, "netherite_pickaxe", 1, 1999, 2031), new Item(38, "enchanted_golden_apple", 8, 0, 0), new Item(39, "firework_rocket", 55, 0, 0), new Item(40, "golden_carrot", 48, 0, 0),
                    new Item(41, "ender_pearl", 16, 0, 0), new Item(44, "totem_of_undying", 1, 0, 0), new Item(45, "totem_of_undying", 1, 0, 0));
            }
            @Override public PilotState state() {
                look.run();
                return state[0];
            }
        };
        Tasks tasks = new Tasks() {
            private Answer ok(String text) {
                System.out.println(text);
                return new Answer(true, text);
            }
            @Override public Answer flyTo(double x, double z, After after) { return ok("Flying to " + (int) x + ", " + (int) z + ", then " + after.name().toLowerCase() + "."); }
            @Override public Answer spiral(double x, double z, int gap) { return ok("Spiral around " + (int) x + ", " + (int) z + " with gap " + gap + "."); }
            @Override public Answer lanes(double x, double z, int gap, int length, float yaw) { return ok("Lanes with gap " + gap + ", " + length + " chunks long, yaw " + yaw + "."); }
            @Override public Answer box(double x1, double z1, double x2, double z2, int gap) { return ok("Searching the box with gap " + gap + "."); }
            @Override public Answer trail() { return new Answer(false, "There is no trail here."); }
            @Override public Answer trail(double x, double z, float yaw) { return ok("Flying to the trail, then following it."); }
            @Override public Answer zigzags(boolean leave) { return new Answer(false, "There is no trail here."); }
            @Override public Answer gap(int chunks) { return ok("The gap is now " + chunks + " chunks."); }
            @Override public Answer height(int y) { return ok("Flying above " + y + "."); }
            @Override public Answer strangers(int blocks) { return ok("Strangers: " + blocks); }
            @Override public Answer pause() {
                now[0] = true;
                return ok("Paused. It circles here.");
            }
            @Override public Answer resume() {
                now[0] = false;
                return ok("Flying on.");
            }
            @Override public Answer logOut() {
                now[1] = false;
                return ok("Logged out.");
            }
            @Override public Answer start() {
                now[1] = true;
                return ok("Logging in.");
            }
            @Override public OptionalLong estimate(double x1, double z1, double x2, double z2, int gap) {
                double w = Math.abs(x2 - x1), h = Math.abs(z2 - z1);
                return OptionalLong.of((long) (Math.max(1, Math.min(w, h) / ((gap == 0 ? 13 : gap) * 16)) * Math.max(w, h) / SPEED));
            }
            @Override public double[] plan(int points) { return Demo.plan(flown, begin); }
        };
        WebSite site = new WebSite(WebSettings.load(folder), pilot, tasks, () -> finds, map, place -> place * 40L);
        Suggestions suggestions = new Suggestions(folder, map.squares());
        suggestions.look(0);
        site.suggest(suggestions);
        site.start();
        Thread.sleep(Long.parseLong(args.length > 3 ? args[3] : "50000"));
        site.stop();
        map.close();
    }

    private static double[] plan(double flown, long begin) {
        double[] line = new double[400];
        double far = flown + (System.currentTimeMillis() - begin) / 1000.0 * SPEED;
        for (int i = 0; i < 200; i++) {
            double[] p = at(far + i * 80);
            line[i * 2] = p[0];
            line[i * 2 + 1] = p[1];
        }
        return line;
    }
}
