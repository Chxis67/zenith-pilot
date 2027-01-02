package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.core.Course;
import dev.chxis.zenithpilot.core.Finds;
import dev.chxis.zenithpilot.core.Item;
import dev.chxis.zenithpilot.core.Pilot;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.Tasks;
import dev.chxis.zenithpilot.core.WorldMap.Age;
import dev.chxis.zenithpilot.nether.Land;
import dev.chxis.zenithpilot.nether.LandMemory;
import dev.chxis.zenithpilot.search.GapTrails;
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

    /** A second trail that leaves the first one, for the demo of following it. */
    private static boolean splits;

    static Age age(int cx, int cz) {
        if (splits && cx > 120 && cx < 300 && Math.abs(cz - 41 + (cx - 120) * 0.8) < 3) return Age.OLD;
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

    /** Made-up portals: a few hundred around the spiral, and as many as a big map has in the nether, along four roads and all over. */
    private static Portals portals(Path folder, long begin) throws Exception {
        var random = new java.util.Random(7);
        var file = new PortalFile();
        for (int i = 0; i < 300; i++) add(file, "overworld", random.nextInt(-500, 500), random.nextInt(-500, 500), begin - i * 7_200_000L);
        add(file, "overworld", 6, 4, begin - 86_400_000L);
        add(file, "overworld", 7, 4, begin - 86_400_000L);
        add(file, "the_nether", 5, 3, begin - 86_400_000L);
        for (int i = 0; i < 33_000; i++) {
            double far = Math.pow(random.nextDouble(), 3) * 200_000;
            int along = (int) (random.nextBoolean() ? far : -far), beside = i % 3 == 0 ? random.nextInt(-3, 4) : (int) (random.nextGaussian() * far / 2);
            add(file, "the_nether", i % 2 == 0 ? along : beside, i % 2 == 0 ? beside : along, begin - i * 60_000L);
        }
        SafeFile.write(folder.resolve(PortalFile.NAME), file.text().getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        return new Portals(folder, new dev.chxis.zenithpilot.task.Disk((text, e) -> { }), System.out::println);
    }

    /** What a flight of 8,000 blocks through the nether leaves, seven chunks to each side. */
    private static LandMemory netherLand(Path folder) {
        var made = new LandMemory(folder.resolve("nether-land"), 200, () -> 30);
        var land = new Land();
        land.memory(made);
        long[] none = new long[Land.LONGS];
        for (int i = 0; i < 500; i++) for (int side = -7; side <= 7; side++) land.came(i - 20, (int) (40 * Math.sin(i / 60.0)) + side, new Land.Blocks(none, none, none, none));
        made.close();
        var known = new LandMemory(folder.resolve("nether-land"), 200, () -> 30);
        known.start();
        return known;
    }

    private static void add(PortalFile file, String dimension, int x, int z, long time) {
        if (PortalFile.isInWorld(x, z)) file.all.get(dimension).put(PortalFile.at(x, z), new PortalFile.Seen(time / 1000, 0));
    }

    /** Only the ground below another flight. */
    private static void make(Path mapFolder, List<double[]> flown, long begin) throws Exception {
        TileStore tiles = new TileStore(mapFolder, 1L << 40, 160);
        Route route = new Route(mapFolder.resolve("overworld").resolve("route.bin"));
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < flown.size(); i++) {
            double[] p = flown.get(i);
            long time = begin - (flown.size() - i) * 1000L;
            route.at(p[0], p[1], time);
            int cx = (int) Math.floor(p[0] / 16), cz = (int) Math.floor(p[1] / 16);
            for (int x = cx - 8; x <= cx + 8; x++) for (int z = cz - 8; z <= cz + 8; z++) {
                if (seen.add((long) x << 32 | z & 0xffffffffL)) tiles.put("overworld", x, z, ground(x, z), age(x, z), time);
            }
            if (tiles.crowded()) tiles.save();
        }
        tiles.save();
        route.save(true);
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
        byte[] rack = new byte[64];
        for (int x = -60; x < 60; x++) for (int z = -60; z < 60; z++) {
            byte[] shades = ground(x, z);
            for (int i = 0; i < 64; i++) rack[i] = (byte) (35 << 2 | (shades[i] & 3) % 3);
            tiles.put("the_nether", x, z, rack.clone(), age(x, z), begin);
        }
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

        // "job-..." flies a real job in the simulator, and the rest only pretends.
        splits = mode.startsWith("job-trail");
        var jobs = !mode.startsWith("job-") ? null : new dev.chxis.zenithpilot.task.DemoJobs(folder, mode.substring(4), new dev.chxis.zenithpilot.core.WorldMap() {
            @Override public Age age(String dimension, int x, int z) { return Demo.age(x, z); }
            @Override public byte[] picture(String dimension, int x, int z, int blocks, int pixels) { return null; }
        });
        if (jobs != null) make(mapFolder, jobs.flown, begin);
        else if (!Files.isDirectory(mapFolder)) make(mapFolder, flown, begin);

        String[] trip = {mode.startsWith("trip") ? mode.equals("trip") ? "in the nether" : "to the first portal" : null};
        double[][] goal = {mode.startsWith("trip") || mode.equals("sent") ? new double[]{52_000, -31_000} : null};
        boolean[] now = {mode.equals("paused"), !mode.equals("offline")};
        PilotState[] state = {null};
        Runnable look = () -> {
            if (jobs != null) {
                state[0] = jobs.state();
                trip[0] = jobs.trip();
                return;
            }
            double[] p = at(flown + (System.currentTimeMillis() - begin) / 1000.0 * SPEED);
            if (mode.equals("trip")) p = new double[]{2000 + (System.currentTimeMillis() - begin) / 1000.0 * 40, -1100, -60};
            if (mode.equals("waiting")) goal[0] = new double[]{p[0] + 100, p[1] + 60};
            boolean queue = mode.equals("queue");
            state[0] = new PilotState("DemoPilot", now[1] && !queue, queue, queue ? 214 : 0, false, now[1], now[0], mode.equals("nether") || mode.equals("trip") && trip[0] != null ? "the_nether" : "overworld", p[0], 212 + 9 * Math.sin(System.currentTimeMillis() / 4000.0), p[1],
                (float) p[2], SPEED + Math.sin(System.currentTimeMillis() / 3000.0), 20, 18, 7, 361, 212, 2, queue ? "Waiting in the queue" : now[0] ? "Paused, circling in the air" : "Spiral, lane 25, gap 40",
                mode.equals("paused") ? "Few rockets left. It lands at 16." : null);
        };
        look.run();
        List<Finds.Find> finds = List.of(
            new Finds.Find(begin - 7_200_000, "overworld", 1400, 64, 640, "Big stash", "chests: 12, shulker boxes: 38. 38 shulker boxes (limit 5). No natural structure recognised here. Called a stash, because it is mostly storage. Score 100 of 100 (enough storage 50, shulker boxes 20, three times the limit 30)", true, 100),
            new Finds.Find(begin - 3_600_000, "overworld", -880, 71, -320, "Maybe a stash", "chests: 21, barrels: 2. The blocks look like a village, and only a few containers don't fit. 6 more chests than a village generates (at most about 15). Score 20 of 100 (a few containers too many for a natural structure 20)", false, 20),
            new Finds.Find(begin - 2_400_000, "overworld", 300, 70, 900, "Farm", "farmland: 250. Enough farmland (farmland: 250; limit 200). Called a farm, because it is mostly pistons, observers, slime or farmland. Score 30 of 100 (enough blocks of players 30)", false, 30),
            new Finds.Find(begin - 1_200_000, "overworld", -300, 70, 900, "Ruin", "anvils: 2. Enough valuable blocks (anvils: 2; limit 2). Called a ruin, because there are blocks of a home but no chest, barrel, shulker box or ender chest. Score 50 of 100 (enough blocks of players 30, enough of them never generate 20)", false, 50),
            new Finds.Find(begin - 600_000, "overworld", 1450, 70, -950, "Big base", "Found before there were scores", true));
        SavedWorldMap map = new SavedWorldMap(mapFolder, 10_000, () -> state[0], () -> plan(flown, begin), () -> finds);
        map.start();
        Files.write(folder.resolve("discord.png"), map.picture("overworld", 0, 0, 6000, 900));

        Pilot pilot = new Pilot() {
            @Override public void follow(Course course) { }
            @Override public Course course() { return null; }
            @Override public void pause(boolean paused) { }
            @Override public boolean paused() { return now[0]; }
            @Override public void flyAbove(int y) { }
            @Override public List<Item> items() { return mode.equals("kit") ? DemoItems.kit() : DemoItems.ALL; }
            @Override public String refuseTrip(double x, double z) {
                PilotState s = state();
                if (!s.online() || s.inQueue()) return "The account isn't in the world.";
                if (!s.dimension().endsWith("overworld")) return "A trip has to start in the overworld.";
                var trip = dev.chxis.zenithpilot.core.NetherTrip.of(s.x(), s.z(), x, z, items());
                if (trip.blocks() < 30_000) return String.format(java.util.Locale.ROOT, "That is %,.0f blocks away, and below 30,000 the portals take longer than the way.", trip.blocks());
                return trip.enough() ? null : "Something is missing: " + trip.missing() + ".";
            }
            @Override public String warnTrip(double x, double z) { return "The map doesn't know the land there. If it is sea, it will probably come out in a cave under it."; }
            @Override public String trip() { return trip[0]; }
            @Override public boolean inTheNether() { return trip[0] != null && state[0].dimension().endsWith("nether"); }
            @Override public Tasks.Answer stopTrip() {
                System.out.println("The trip is ended");
                trip[0] = null;
                return new Tasks.Answer(true, "It can't wait in the air in the nether, so it logs out. When you start it, it goes on with the trip.");
            }
            @Override public int heldSlot() { return 37; }
            private volatile boolean swap = true, airplace = true;
            private volatile boolean records = true;
            @Override public List<dev.chxis.zenithpilot.core.Moment> moments() {
                return List.of(new dev.chxis.zenithpilot.core.Moment(System.currentTimeMillis() - 5_000_000, dev.chxis.zenithpilot.core.Moment.Kind.LOGGED_OUT, "Logged out: a player was 41 blocks away", "Climbing, at Y 204", "b.gz"),
                    new dev.chxis.zenithpilot.core.Moment(System.currentTimeMillis() - 90_000_000, dev.chxis.zenithpilot.core.Moment.Kind.DISCONNECTED, "Lost the connection: Timed out", "", "a.gz"));
            }
            @Override public boolean recordsMoments() { return records; }
            @Override public Tasks.Answer recordMoments(boolean on) { records = on;
                return new Tasks.Answer(true, on ? "It records bad moments from now on." : "It doesn't record bad moments any more. Those that are there stay.");
            }
            @Override public boolean savesElytra() { return swap; }
            @Override public Tasks.Answer saveElytra(boolean on) {
                swap = on;
                return new Tasks.Answer(true, on ? "It saves the elytra with the chestplate again, as soon as that is safe."
                    : "It wears the elytra all the time now, which costs about 18 durability a minute, so a new one with Unbreaking III lasts about 23 minutes.");
            }
            private volatile boolean remember;
            @Override public boolean remembersNether() { return remember; }
            @Override public Tasks.Answer rememberNether(boolean on) {
                remember = on;
                return new Tasks.Answer(true, on ? "From the next trip on it also chooses its way by nether land from earlier trips."
                    : "It chooses its way only by what it sees on the trip itself. It still writes down what it sees.");
            }
            @Override public boolean airPortals() { return airplace; }
            @Override public Tasks.Answer airPortals(boolean on) {
                if (trip[0] != null) return new Tasks.Answer(false, "It is on a trip, and builds all portals of a trip the same way. Try again after it. If the server takes no blocks in the air, it builds on the ground by itself.");
                airplace = on;
                return new Tasks.Answer(true, on ? "It builds portals in the air, from the next one on." : "It builds portals on the ground from the next one on, where it has to find a good place first and monsters can reach it.");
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
            @Override public Answer flyTo(double x, double z, There t) {
                goal[0] = new double[]{x, z};
                return ok("Flying to " + (int) x + ", " + (int) z + ", then " + t.after().name().toLowerCase() + ", gap " + t.gap() + ".");
            }
            @Override public Answer goThroughNether(double x, double z, There t) {
                String why = pilot.refuseTrip(x, z);
                return why != null ? new Answer(false, why) : ok("Through the nether to about " + (int) x + ", " + (int) z + ", then " + t.after().name().toLowerCase() + ", gap " + t.gap() + ".");
            }
            @Override public String planDimension() { return "minecraft:overworld"; }
            @Override public Goal goal() {
                if (goal[0] == null) return null;
                PilotState s = pilot.state();
                int by = s.dimension().endsWith("nether") ? 8 : 1;
                double blocks = Math.hypot(goal[0][0] - s.x() * by, goal[0][1] - s.z() * by);
                return new Goal("minecraft:overworld", goal[0][0], goal[0][1], blocks, trip[0] == null ? blocks / SPEED : dev.chxis.zenithpilot.core.NetherTrip.usualSeconds(blocks, by == 8), mode.equals("waiting"));
            }
            private int from = 30_000, score = 40;
            @Override public int discordFrom() { return score; }
            @Override public Answer discordFrom(int score) {
                this.score = score;
                return ok("Discord hears about finds with a score of " + score + " or more. The rest is only in the list of finds.");
            }
            @Override public int netherFrom() { return from; }
            @Override public Answer netherFrom(int blocks) {
                if (blocks < 30_000) return new Answer(false, "Give a number of blocks from 30,000 on. Shorter trips through the nether are refused.");
                from = blocks;
                return ok("It takes the nether from " + blocks + " blocks on.");
            }
            @Override public dev.chxis.zenithpilot.core.Choice choose(double x, double z) {
                PilotState s = pilot.state();
                return dev.chxis.zenithpilot.core.Choice.of(dev.chxis.zenithpilot.core.Way.from(s, pilot.items(), x, z, pace(), pilot.savesElytra()), dev.chxis.zenithpilot.core.NetherTrip.from(s, pilot.items(), x, z), pilot.refuseTrip(x, z), from, dev.chxis.zenithpilot.task.Times::text);
            }
            @Override public Answer travel(double x, double z, There t, boolean nether) {
                var c = choose(x, z);
                if (c.nether() != nether) return new Answer(false, "Nothing has started, because the best way has just changed. " + c.why());
                return nether ? goThroughNether(x, z, t) : flyTo(x, z, t);
            }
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
        WebSite site = new WebSite(WebSettings.load(folder), pilot, jobs != null ? jobs.tasks() : tasks, () -> finds, map, place -> place * 40L);
        Suggestions suggestions = new Suggestions(folder, map.squares());
        suggestions.look(0);
        site.suggest(suggestions);
        GapTrails gapTrails = new GapTrails(map.squares());
        gapTrails.look(0);
        site.foresee(gapTrails);
        site.show(portals(folder, begin));
        site.show(netherLand(folder));
        var diary = new dev.chxis.zenithpilot.task.Diary(folder.resolve("diary-demo"), new dev.chxis.zenithpilot.task.Disk((text, e) -> { }), () -> finds, java.time.ZoneId.systemDefault(), d -> { });
        // Some days before, and one of them without flying.
        if (!mode.equals("paused")) for (int day = 40; day > 0; day--) if (day != 3) for (int i = 0; i < 400 + day * 7 % 50 * 60; i++) {
            diary.tick(new PilotState("DemoPilot", true, false, 0, false, true, false, "minecraft:overworld", i * 90.0, 300, 0, 0, 31, 20, 20, i < 300 || day % 4 > 0 ? 7 : 6, 400, 600 - i / 40, 2, "", ""), begin - day * 86_400_000L + i);
        }
        for (int i = 0; i < 20_000; i++) diary.tick(new PilotState("DemoPilot", true, false, 0, false, true, false, "minecraft:overworld", i * 31.0, 300, 0, 0, 31, 20, 20, 7, 400 - i / 1500, 212, 2, "", ""), System.currentTimeMillis());
        site.count(diary);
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
