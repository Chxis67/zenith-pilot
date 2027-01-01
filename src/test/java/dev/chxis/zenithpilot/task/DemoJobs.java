package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.follow.TrailBrain;
import dev.chxis.zenithpilot.core.Finds.Find;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.Tasks;
import dev.chxis.zenithpilot.core.Tasks.After;
import dev.chxis.zenithpilot.core.WorldMap;
import dev.chxis.zenithpilot.world.DemoItems;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** For the demo of the website: the real jobs, flown by the simulator for a while before it starts. All places are made up. */
public final class DemoJobs {
    /** Where it flew, every second. */
    public final List<double[]> flown = new ArrayList<>();
    private final Sim sim = new Sim(-900, 640, -90);
    private final FlightTasks tasks;
    private final String kind;
    private long ticked = -1;
    private volatile boolean circles = true;

    public DemoJobs(Path folder, String kind, WorldMap ages) throws Exception {
        this.kind = kind;
        sim.view = 8;
        sim.items = DemoItems.kit();
        Link link = new Link() {
            @Override public void logOut() { sim.online = false; }
            @Override public void logIn() { sim.online = true; }
            @Override public boolean chunkLoaded(int x, int z) { return Math.max(Math.abs(x - (int) Math.floor(sim.x / 16)), Math.abs(z - (int) Math.floor(sim.z / 16))) <= sim.view; }
        };
        Path own = Files.createDirectories(folder.resolve("job"));
        Files.deleteIfExists(own.resolve("task.json"));
        List<Find> noted = new ArrayList<>();
        if (kind.equals("trail")) {
            // Trails from before, in a file of an older version.
            List<TrailBrain.Branch> before = new ArrayList<>();
            for (int i = 0; i < 14; i++) {
                before.add(new TrailBrain.Branch(new Vec2(9000 + i * 5300, 4000 - i * 700), i * 47 % 360));
                if (i % 5 > 0) noted.add(new Find(1_798_000_000_000L - i * 90_000_000L, "minecraft:overworld", 9000 + i * 5300, 200, 4000 - i * 700, "Side trail", "", false));
            }
            Files.writeString(own.resolve("trail-1798100000000.json"), SavedTask.GSON.toJson(new TrailBrain.Memory(new Vec2(90_000, -7000), -90, 81_000, before, List.of())));
        }
        tasks = new FlightTasks(own, sim, ages, link, (ping, tone, title, text, dim, x, z) -> System.out.println(title + ": " + text), f -> { }, noted, new Disk((text, e) -> System.out.println(text)));
        tasks.rounds(() -> circles, on -> circles = on, (f, whole) -> System.out.println("Flown around " + f.title() + ", all the way: " + whole));
        tasks.begin();
        switch (kind) {
            case "box", "paused", "out" -> {
                tasks.box(0, 0, 4800, 2400, 15);
                fly(500);
                if (kind.equals("paused")) tasks.pause();
                if (kind.equals("out")) tasks.logOutFor(30);
            }
            case "box-start" -> {
                tasks.box(6000, 3000, 9200, 5000, 15);
                fly(20);
            }
            case "spiral" -> {
                tasks.spiral(Double.NaN, Double.NaN, 15);
                fly(700);
            }
            case "round" -> {
                tasks.spiral(Double.NaN, Double.NaN, 15);
                fly(700);
                tasks.found(new Find(1, "minecraft:overworld", (int) sim.x + 150, 64, (int) sim.z + 120, "Stash", "", false));
                fly(16);
            }
            case "kept", "kept-far", "kept-nether" -> {
                tasks.spiral(Double.NaN, Double.NaN, 15);
                fly(700);
                tasks.box(0, 0, 4800, 2400, 15);
                fly(300);
                tasks.lanes(Double.NaN, Double.NaN, 15, 200, 0);
                fly(200);
                if (kind.equals("kept")) break;
                tasks.flyTo(2000, 2000, After.CIRCLE);
                sim.x += 40_000;
                if (kind.equals("kept-nether")) sim.dimension = "the_nether";
                ticked = System.currentTimeMillis();
            }
            case "lanes" -> {
                tasks.lanes(Double.NaN, Double.NaN, 15, 200, 0);
                fly(420);
            }
            case "trail" -> {
                tasks.trail();
                fly(260);
            }
            case "place", "trip", "trip-start" -> {
                if (kind.equals("place")) tasks.flyTo(14_000, -6_000, After.CIRCLE);
                else tasks.goThroughNether(52_000, -31_000, new Tasks.There(After.SPIRAL, 15, 0, Float.NaN));
                fly(60);
                if (kind.equals("trip")) {
                    sim.dimension = "the_nether";
                    sim.trip = "in the nether";
                    sim.x = 2200;
                    sim.z = -1300;
                    sim.yaw = -120;
                }
            }
            case "circle" -> {
                tasks.flyTo(1500, 900, After.CIRCLE);
                fly(200);
            }
            default -> fly(30);
        }
        ticked = System.currentTimeMillis();
    }

    private void fly(int seconds) {
        for (int i = 0; i < seconds; i++) {
            sim.fly(20);
            tasks.tick();
            flown.add(new double[]{sim.x, sim.z});
        }
    }

    public Tasks tasks() { return tasks; }
    public String trip() { return sim.trip; }

    /** In real time from here on. */
    public synchronized PilotState state() {
        for (; ticked < System.currentTimeMillis() - 1000; ticked += 1000) {
            if (sim.online && !kind.startsWith("trip")) fly(1);
            else if (sim.online) sim.fly(20);
        }
        PilotState s = sim.state();
        return new PilotState("DemoPilot", s.online(), false, 0, false, s.online(), s.paused(), s.dimension(), s.x(), 212, s.z(), s.yaw(), s.online() ? s.blocksPerSecond() : 0, 20, 18, 7, 361, 212, 2,
            s.online() ? s.paused() ? "Circling" : (s.dimension().equals("the_nether") ? "Nether trip, in the nether. " : "") + "Flying" : "Logged out: a stranger came close", null);
    }
}
