package dev.chxis.zenithpilot.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouteTest {
    private static final long NOW = 1_760_000_000_000L;
    @TempDir Path folder;

    private static List<int[]> all(Route route) { return route.near(-1e8, -1e8, 1e8, 1e8, 0, 100_000); }

    @Test void straightStretchesAreShort() throws IOException {
        Route route = new Route(folder.resolve("a/route.bin"));
        long t = NOW;
        for (int i = 0; i <= 200; i++) route.at(i * 30, 0, t += 1000);
        for (int i = 1; i <= 100; i++) route.at(6000, i * 30, t += 1000);
        route.save(true);
        assertTrue(route.size() < 8, "points: " + route.size());
        List<int[]> lines = all(new Route(folder.resolve("a/route.bin")));
        assertEquals(1, lines.size());
        int[] line = lines.getFirst();
        assertArrayEquals(new int[]{0, 0}, new int[]{line[0], line[1]});
        assertArrayEquals(new int[]{6000, 3000}, new int[]{line[line.length - 2], line[line.length - 1]});
        // The corner is still there.
        double off = 1e9;
        for (int i = 2; i < line.length; i += 2) off = Math.min(off, Raster.distance(6000, 0, line[i - 2], line[i - 1], line[i], line[i + 1]));
        assertTrue(off < 35, "corner off by " + off);
    }

    @Test void aBreakStartsANewLine() throws IOException {
        Route route = new Route(folder.resolve("route.bin"));
        for (int i = 0; i < 10; i++) route.at(i * 30, 0, NOW + i * 1000);
        for (int i = 0; i < 10; i++) route.at(9000 + i * 30, 0, NOW + 20_000 + i * 1000);
        assertEquals(2, all(route).size());
        assertEquals(1, route.near(8000, -10, 10_000, 10, 0, 1000).size());
        assertEquals(0, route.near(8000, 10, 10_000, 20, 0, 1000).size());
        route.save(false);
        route.at(9400, 0, NOW + 31_000);
        route.save(true);
        assertEquals(2, all(new Route(folder.resolve("route.bin"))).size());
    }

    @Test void halfARecordIsCutOff() throws IOException {
        Path file = folder.resolve("route.bin");
        Route route = new Route(file);
        for (int i = 0; i < 10; i++) route.at(i * 30, 0, NOW + i * 1000);
        route.save(true);
        long size = Files.size(file);
        Files.write(file, new byte[5], StandardOpenOption.APPEND);
        assertEquals(1, all(new Route(file)).size());
        assertEquals(size, Files.size(file));
    }

    @Test void longRoutesAreThinnedOut() throws IOException {
        Route route = new Route(folder.resolve("route.bin"));
        for (int i = 0; i < 20_000; i++) route.at(300 * Math.sin(i / 5.0) + i * 10, 300 * Math.cos(i / 5.0), NOW + i * 1000);
        int points = 0;
        for (int[] line : route.near(-1e8, -1e8, 1e8, 1e8, 0, 500)) points += line.length / 2;
        assertTrue(points > 50 && points <= 501, "points: " + points);
    }
}
