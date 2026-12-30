package dev.chxis.zenithpilot.fly;

import com.zenith.util.math.MutableVec3d;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class RecorderTest {
    @Test void countsFromTheChunkItBeganIn() {
        var recorder = new Recorder(Path.of("unused"));
        recorder.chunk(-77161, 48225);
        recorder.ping();
        recorder.tick(-1234567.5, 480, 771600.25, new MutableVec3d(-2, -0.5, 0), 90, 39.2f, true, 7, 0, 30);
        recorder.push(0.1, 0, 0);
        recorder.movedBack(-1234569.5, 479.5, 771600.25, true);
        var lines = recorder.lines();
        assertEquals(4, lines.size());
        assertTrue(lines.get(0).contains(" CHUNK 0 0 "), lines.get(0));
        assertTrue(lines.get(1).contains(" TICK 8.500 480.000 0.250 speed -2.000 -0.500 0.000"), lines.get(1));
        assertTrue(lines.get(1).contains("ahead 30 pings 1 pongs 0 rounds 7 chestplate"), lines.get(1));
        assertTrue(lines.get(3).contains(" BACK 6.500 479.500 0.250 by the anti-cheat"), lines.get(3));
        for (String l : lines) assertFalse(l.contains("123456") || l.contains("7716"), l);
    }
}
