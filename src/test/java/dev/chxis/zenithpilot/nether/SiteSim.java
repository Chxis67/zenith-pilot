package dev.chxis.zenithpilot.nether;

import dev.chxis.zenithpilot.ground.Blocks;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.Frame;
import dev.chxis.zenithpilot.ground.Kind;
import dev.chxis.zenithpilot.ground.NetherSites;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

/**
 * Whether lava that only begins to run when somebody comes near gets to the places the bot picks for building. Run by hand:
 * folder of strips, which ones, tries for each, first seed. It lands ten seconds after it has picked one and is there for thirty.
 */
public final class SiteSim {
    private static final int LANDS = 200, STAYS = 600, NEAR = 4;

    /** What the bot sees: lava that has run counts, lava that will run doesn't. */
    private record World(Terrain land, Flow flow) implements Blocks {
        @Override public Kind at(int x, int y, int z) {
            if (flow.lava(x, y, z)) return Kind.LAVA;
            return switch (land.block(x, y, z)) {
                case Terrain.SOLID -> Kind.GROUND;
                case Terrain.LAVA -> Kind.LAVA;
                case Terrain.SOFT -> Kind.PLANT;
                default -> Kind.AIR;
            };
        }
        @Override public int top(int x, int z) { return 128; }
    }

    private static boolean near(Flow flow, Land land, Cell c, int far, int up) {
        for (int dx = -far; dx <= far; dx++) for (int dz = -far; dz <= far; dz++) for (int dy = 0; dy <= up; dy++) {
            int x = c.x() + dx, y = c.y() + dy, z = c.z() + dz;
            if (flow != null ? flow.lava(x, y, z) : land.coming(x, y, z)) return true;
        }
        return false;
    }

    public static void main(String[] a) throws Exception {
        List<Path> files;
        try (var all = Files.list(Path.of(a[0]))) {
            files = all.filter(f -> f.toString().endsWith(".strip") && (a[1].equals("all") || List.of(a[1].split(",")).stream().anyMatch(n -> f.getFileName().toString().startsWith(n)))).sorted().toList();
        }
        int picked = 0, none = 0, reached = 0, feet = 0, foreseen = 0, refused = 0, other = 0;
        String first = "";
        for (Path file : files) {
            Terrain t = Terrain.read(file).findRoom();
            for (long seed = Long.parseLong(a[3]); seed < Long.parseLong(a[3]) + Integer.parseInt(a[2]); seed++) {
                Random r = new Random(seed * 7919);
                double x = 0, z = 0;
                for (int i = 0; i < 1000; i++) {
                    x = t.x * 16 + 120 + r.nextInt(t.width * 16 - 240);
                    z = t.z * 16 + 120 + r.nextInt(t.length * 16 - 240);
                    if (t.inRoom(x, 80, z)) break;
                }
                int cx = Land.chunk(x), cz = Land.chunk(z), tick = 0;
                Flow flow = new Flow(t, seed, (bx, by, bz, lava) -> { });
                flow.around(cx, cz, 5);
                // It has been in sight for a while.
                for (int before = r.nextInt(600); tick < before; tick++) flow.tick(tick);
                World world = new World(t, flow);
                NetherSites sites = new NetherSites();
                while (sites.rounds() == 0) sites.look(world, x, z, false);
                if (sites.found().isEmpty()) {
                    none++;
                    continue;
                }
                picked++;
                Land land = new Land();
                for (int i = -5; i <= 5; i++) for (int j = -5; j <= 5; j++) land.came(cx + i, cz + j, t.at(cx + i, cz + j).blocks());
                do land.settle((p, q) -> true); while (!land.followed());
                Cell site = sites.found().getFirst();
                boolean coming = near(null, land, site, NEAR, 4);
                if (coming) {
                    refused++;
                    if (sites.found().stream().anyMatch(c -> !near(null, land, c, NEAR, 4))) other++;
                }
                Frame frame = Frame.near(world, site, Frame.REACH);
                boolean hit = false, onFeet = false;
                for (int end = tick + LANDS + STAYS; tick < end; tick++) {
                    flow.tick(tick);
                    if (tick < end - STAYS) continue;
                    hit |= near(flow, null, site, NEAR, 4);
                    if (frame != null) onFeet |= near(flow, null, frame.cell(2, 0), 1, 2);
                }
                if (hit) reached++;
                if (onFeet) feet++;
                if (hit && coming) foreseen++;
                if (onFeet && first.isEmpty()) first = file.getFileName() + " seed " + seed;
            }
        }
        System.out.printf("%d places picked, %d tries without any | lava came within %d blocks at %d of them, and to where it stands at %d (%s) | %d of the first are foreseen, refusing those where it is coming refuses %d, and %d of these have another place%n", picked, none, NEAR, reached, feet, first, foreseen, refused, other);
    }
}
