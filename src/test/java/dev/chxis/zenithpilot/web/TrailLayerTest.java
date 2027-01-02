package dev.chxis.zenithpilot.web;

import dev.chxis.zenithpilot.core.Followed;
import dev.chxis.zenithpilot.core.Followed.Begin;
import dev.chxis.zenithpilot.core.Followed.End;
import dev.chxis.zenithpilot.core.Tasks.Split;
import dev.chxis.zenithpilot.task.Disk;
import dev.chxis.zenithpilot.world.Portals;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TrailLayerTest {
    private static final String HERE = "minecraft:overworld";
    private static final TrailLayer.Box ALL = new TrailLayer.Box(-6e7, -6e7, 6e7, 6e7);
    @TempDir Path folder;

    private static Followed line(int number, Begin begin, End end, int... points) { return new Followed(number, HERE, begin, end, 5000, 9000, 1234.5, 16, points); }

    private static String lines(TrailLayer.Box box, double step, List<Followed> all) {
        ArrayNode out = WebSettings.JSON.createArrayNode();
        new TrailLayer("overworld", box, step).lines(out, all);
        return out.toString();
    }

    private static ArrayNode marks(TrailLayer.Box box, double step, List<Followed> all, List<Split> open, Portals portals) {
        ArrayNode out = WebSettings.JSON.createArrayNode();
        new TrailLayer("overworld", box, step).marks(out, all, open, portals);
        return out;
    }

    private static List<String> kinds(ArrayNode marks) {
        List<String> all = new ArrayList<>();
        for (JsonNode m : marks) all.add(m.path("kind").asString() + " " + m.path("x").asInt() + " " + m.path("z").asInt());
        return all;
    }

    @Test void onlyWhatIsInView() {
        Followed there = line(1, Begin.FOUND, End.ENDED, 0, 0, 1000, 0, 1000, 1000, 2000, 1000, 2000, 0, 3000, 0);
        Followed nether = new Followed(2, "minecraft:the_nether", Begin.FOUND, null, 0, 0, 0, 16, new int[]{0, 0, 50, 50});
        assertEquals("[[0,0,1000,0,1000,1000,2000,1000,2000,0,3000,0]]", lines(ALL, 1, List.of(there, nether)));
        // It leaves the box and comes back.
        assertEquals("[[0,0,1000,0,1000,1000],[2000,1000,2000,0,3000,0]]", lines(new TrailLayer.Box(-100, -100, 5000, 100), 1, List.of(there)));
        assertEquals("[]", lines(new TrailLayer.Box(5000, 0, 6000, 100), 1, List.of(there)));
        // From far away the corners can't be seen.
        assertEquals("[[0,0,3000,0]]", lines(ALL, 2000, List.of(there)));
    }

    @Test void manyLongTrailsAreThinnedOut() {
        List<Followed> all = new ArrayList<>();
        for (int k = 0; k < 60; k++) {
            int[] points = new int[2000];
            for (int i = 0; i < 1000; i++) {
                points[2 * i] = i * 200;
                points[2 * i + 1] = k * 3000 + i % 2 * 100;
            }
            all.add(line(k + 1, Begin.FOUND, End.ENDED, points));
        }
        String text = lines(ALL, 0, all);
        assertTrue(text.chars().filter(c -> c == ',').count() <= 2 * TrailLayer.MOST_POINTS + 120);
        assertEquals(60, marks(ALL, 0, all, List.of(), null).valueStream().filter(m -> m.path("kind").asString().equals("END")).count());
        assertTrue(marks(ALL, 5000, all, List.of(), null).size() < 20);
    }

    @Test void marksWhatIsDoneAndWhatIsOpen() {
        List<Followed> all = List.of(line(1, Begin.FOUND, End.GAP, 0, 0, 1000, 0), line(2, Begin.AGAIN, End.ENDED, 2000, 0, 3000, 0), line(3, Begin.SPLIT, End.LEFT, 500, 0, 500, 900),
                line(4, Begin.SPLIT, End.ENDED, 800, 800), line(5, Begin.WENT_ON, null, 500, 900, 500, 1500), line(6, Begin.UNKNOWN, null, 9000, 0, 9500, 0));
        List<Split> open = List.of(new Split(7, false, HERE, 700, 0, 180, 4000, 300, 10, true, false), new Split(8, true, HERE, 3500, 50, 90, 0, Double.NaN, Double.NaN, false, true),
                new Split(9, false, "minecraft:the_end", 0, 0, 0, 0, 0, 0, false, false));
        ArrayNode marks = marks(ALL, 1, all, open, null);
        assertEquals(List.of("SPLIT 700 0", "LEFT 3500 50", "END 3000 0", "NOTHING 800 800", "TAKEN 500 0", "WENT_ON 500 900", "FOUND 0 0"), kinds(marks));
        assertEquals(7, marks.get(0).path("number").asInt());
        assertTrue(marks.get(0).path("own").asBoolean() && marks.get(1).path("going").asBoolean() && marks.get(1).path("blocks").isNull());
        assertEquals(1235, marks.get(2).path("followed").asInt());
        assertEquals(0, marks.get(4).path("yaw").asInt()); // it flew south from there
        assertEquals(-90, marks.get(6).path("yaw").asInt());
        // What is open stays when there is only room for one.
        assertEquals(List.of("SPLIT 700 0"), kinds(marks(new TrailLayer.Box(-100, -100, 8000, 2000), 1000, all, open, null)));
    }

    @Test void onlyPortalsOnATrail() throws IOException {
        // At 1000, far away from it, and at its end.
        Files.writeString(folder.resolve("portals.txt"), "o 62 5 1760000000\no 62 40 1760000000\no 187 -3 1750000000\nn 62 0 1750000000\n");
        Portals portals = new Portals(folder, new Disk((text, e) -> { }), text -> { });
        ArrayNode marks = marks(ALL, 1, List.of(line(1, Begin.UNKNOWN, End.ENDED, 0, 0, 3000, 0)), List.of(), portals);
        assertEquals(List.of("END 3000 0", "PORTAL 1000 88", "PORTAL 3000 -40").stream().sorted().toList(), kinds(marks).stream().sorted().toList());
        for (JsonNode m : marks) if (m.path("kind").asString().equals("PORTAL")) assertEquals(m.path("x").asInt() == 3000, m.path("leads").asBoolean());
    }
}
