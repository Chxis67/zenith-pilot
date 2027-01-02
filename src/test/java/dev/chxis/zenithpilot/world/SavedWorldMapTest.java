package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.core.Finds;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.WorldMap.Age;
import dev.chxis.zenithpilot.trip.Coast;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SavedWorldMapTest {
    private static final long NOW = 1_760_000_000_000L;
    @TempDir Path folder;

    static PilotState state(boolean online, boolean queue) {
        return new PilotState("Tester", online, queue, 0, false, true, false, "minecraft:overworld", 100, 200, 100, 0, 30, 20, 20, 5, 400, 100, 1, "", null);
    }

    private SavedWorldMap map(PilotState state) {
        return new SavedWorldMap(folder, 100, () -> state, () -> new double[]{100, 100, 200, 100}, () -> List.of(new Finds.Find(NOW, "overworld", 64, 60, 64, "Stash", "", true)));
    }

    public static void fill(SavedWorldMap map) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            byte[] colors = new byte[64];
            Arrays.fill(colors, (byte) (1 << 2 | 2));
            map.arrived(new SavedWorldMap.Look("overworld", x, z, colors, x == 8 ? Age.OLD : Age.NEW, NOW));
        }
    }

    private static int[] wait(dev.chxis.zenithpilot.core.WorldMap.Seen seen, int x, int z) throws InterruptedException {
        for (int i = 0; i < 500; i++) {
            int[] rows = seen.square(x, z);
            if (rows != null) return rows;
            Thread.sleep(10);
        }
        throw new AssertionError("never read");
    }

    /** Land that was seen first too long ago doesn't count as searched, until it arrives again. */
    @Test void landCountsAsSearchedForAWhile() throws InterruptedException {
        long now = System.currentTimeMillis(), month = 2_629_746_000L;
        SavedWorldMap map = map(state(true, false));
        map.arrived(new SavedWorldMap.Look("overworld", -1, 2, new byte[64], Age.NEW, now - month));
        map.arrived(new SavedWorldMap.Look("overworld", -2, 2, new byte[64], Age.NEW, now - 13 * month));
        map.close();
        map = map(state(true, false));
        assertNull(map.seen("overworld", 12).square(-1, 0), "not read yet");
        assertEquals(1 << 31, wait(map.seen("overworld", 12), -1, 0)[2]);
        assertEquals(3 << 30, wait(map.seen("overworld", 0), -1, 0)[2]);
        assertEquals(0, wait(map.seen("the_nether", 0), -1, 0)[2]);
        assertEquals(1 << 31, wait(map.seen("overworld", 12), -1, 0)[2]);
        map.arrived(new SavedWorldMap.Look("overworld", -2, 2, new byte[64], Age.NEW, now));
        for (int i = 0; i < 500 && map.seen("overworld", 12).square(-1, 0)[2] != 3 << 30; i++) Thread.sleep(10);
        assertEquals(3 << 30, map.seen("overworld", 12).square(-1, 0)[2], "it has just seen that again");
        map.close();
    }

    @Test void howMuchOfAWayWasSeen() {
        SavedWorldMap map = map(state(true, false));
        for (int x = -10; x < 10; x++) map.arrived(new SavedWorldMap.Look("the_nether", x, 0, new byte[64], Age.NEW, NOW));
        map.close();
        assertEquals(1, map.seen("the_nether", -150, 8, 150, 8));
        assertEquals(0.5, map.seen("the_nether", 0, 8, 319, 8), 0.06);
        assertEquals(0, map.seen("the_nether", 9000, 0, 14000, 0));
        assertEquals(0, map.seen("overworld", 0, 8, 100, 8));
        assertEquals(1, map.seen("the_nether", 5, 5, 5, 5));
    }

    /** For the way out of the nether: a portal there comes out within 16 blocks. */
    @Test void knowsLandAndSea() {
        SavedWorldMap map = map(state(true, false));
        for (int x = 0; x < 40; x++) for (int z = 0; z < 16; z++) {
            byte[] colors = new byte[64];
            Arrays.fill(colors, (byte) ((x < 20 ? MapColors.WATER : 1) << 2 | 2));
            map.arrived(new SavedWorldMap.Look("overworld", x, z, colors, Age.NEW, NOW));
        }
        map.close();
        var coast = map.coast(320, 128, 600);
        assertEquals(Coast.Is.SEA, coast.at(200, 128));
        assertEquals(Coast.Is.LAND, coast.at(400, 128));
        assertEquals(Coast.Is.LAND, coast.at(310, 128), "the shore is within its reach");
        assertEquals(Coast.Is.UNKNOWN, coast.at(200, 600));
        assertEquals(Coast.Is.UNKNOWN, coast.at(-60, 128));
        assertEquals(Coast.Is.UNKNOWN, coast.at(90_000, 0), "not on this piece");
    }

    /** The website looks for these colours in the tiles to put its own there. */
    @Test void theWebsiteKnowsTheColoursOfChunks() throws IOException {
        String js;
        try (var in = SavedWorldMap.class.getResourceAsStream("/zenith-pilot-web/map.js")) { js = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8); }
        byte[] signs = {Tile.NEW, Tile.OLD, Tile.OLD_1_12};
        String[] names = {"fresh", "old", "ancient"};
        for (int level : new int[]{1, 9}) for (int i = 0; i < 3; i++) {
            String color = String.format("%s: '#%06x'", names[i], SavedWorldMap.ageColor(signs[i], level, true, true, true) & 0xffffff);
            assertTrue(js.contains(color), color);
        }
    }

    @Test void drawsAPicture() throws IOException {
        SavedWorldMap map = map(state(true, false));
        fill(map);
        map.close();
        byte[] png = map.picture("minecraft:overworld", 128, 128, 512, 512);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertEquals(512, image.getWidth());
        assertEquals(SavedWorldMap.UNSEEN, image.getRGB(20, 20) & 0xffffff);
        assertEquals(MapColors.RGB[1 << 2 | 2], image.getRGB(330, 330) & 0xffffff);
        int old = image.getRGB(128 + 8 * 16 + 8, 330);
        assertEquals(true, (old >> 16 & 255) > (old >> 8 & 255));
        assertEquals(0xf43f5e, image.getRGB(228, 228) & 0xffffff);
        assertEquals(0xfacc15, image.getRGB(192, 192) & 0xffffff);
        assertNull(map.picture("overworld", 900_000, 0, 512, 512));
        assertNull(map.picture("../secret", 0, 0, 512, 512));
    }

    @Test void tilesAreReadablePictures() throws IOException {
        SavedWorldMap map = map(state(true, false));
        fill(map);
        map.close();
        BufferedImage terrain = ImageIO.read(new ByteArrayInputStream(map.terrain("overworld", 1, 0, 0)));
        assertEquals(256, terrain.getWidth());
        assertEquals(0xff000000 | MapColors.RGB[1 << 2 | 2], terrain.getRGB(5, 5));
        assertEquals(0, terrain.getRGB(200, 200) >>> 24);
        BufferedImage ages = ImageIO.read(new ByteArrayInputStream(map.ages("overworld", 1, 0, 0, false, true, true)));
        assertEquals(32, ages.getWidth());
        assertEquals(0, ages.getRGB(3, 3) >>> 24);
        assertEquals(0xe5343f, ages.getRGB(8, 3) & 0xffffff);
        assertNull(map.terrain("overworld", 1, 9, 9));
    }

    @Test void theQueueStaysOffTheMap() {
        SavedWorldMap map = map(state(false, true));
        fill(map);
        assertEquals(Age.UNKNOWN, map.age("overworld", 3, 3));
        map.close();
        assertNull(map.terrain("overworld", 1, 0, 0));
    }

    private static Age soon(SavedWorldMap map, int x, int z) throws InterruptedException {
        for (int i = 0; i < 200 && map.age("minecraft:overworld", x, z) == Age.UNKNOWN; i++) Thread.sleep(10);
        return map.age("overworld", x, z);
    }

    @Test void agesAreKnownWhileFlyingAndAfterARestart() throws InterruptedException {
        SavedWorldMap map = map(state(true, false));
        fill(map);
        assertEquals(Age.OLD, soon(map, 8, 3));
        assertEquals(Age.NEW, soon(map, 3, 3));
        map.close();
        SavedWorldMap again = map(state(true, false));
        assertEquals(Age.UNKNOWN, again.age("overworld", 8, 3));
        assertEquals(Age.OLD, soon(again, 8, 3));
        assertEquals(Age.NEW, soon(again, 3, 3));
        // Sent again from the server's disk.
        again.arrived(new SavedWorldMap.Look("overworld", 3, 3, new byte[64], Age.OLD, NOW + 3_600_000));
        again.close();
        assertEquals(Age.NEW, again.age("overworld", 3, 3));
        assertNotNull(again.terrain("overworld", 14, 0, 0));
    }

    @Test void askingForAgesNeverWaits() throws Exception {
        SavedWorldMap map = map(state(true, false));
        fill(map);
        assertEquals(Age.OLD, soon(map, 8, 3));
        CountDownLatch locked = new CountDownLatch(1), done = new CountDownLatch(1);
        // As if writing took very long.
        Thread busy = new Thread(() -> {
            synchronized (map.tiles) {
                locked.countDown();
                try {
                    done.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        busy.start();
        assertTrue(locked.await(5, TimeUnit.SECONDS));
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
                for (int i = 0; i < 200_000; i++) {
                    assertEquals(Age.OLD, map.age("minecraft:overworld", 8, 3));
                    assertEquals(Age.UNKNOWN, map.age("overworld", 5000 + i % 3000, i / 100));
                }
            });
        } finally {
            done.countDown();
            busy.join();
            map.close();
        }
    }
}
