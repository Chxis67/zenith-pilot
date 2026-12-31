package dev.chxis.zenithpilot.task;

import dev.chxis.zenithpilot.core.Finds;
import dev.chxis.zenithpilot.core.PilotState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DiaryTest {
    private static final long HOUR = 3_600_000;
    @TempDir Path folder;
    private final Disk disk = new Disk((text, e) -> fail(text, e));
    private final List<Diary.Day> told = new ArrayList<>();
    private final List<Finds.Find> finds = new ArrayList<>();

    /** The folder is deleted after each test, so nothing may still be written then. */
    @AfterEach void written() { disk.awaitDone(); }

    private Diary diary(String zone) throws IOException { return new Diary(folder, disk, () -> finds, ZoneId.of(zone), told::add); }

    private static PilotState at(double x, int left, int elytras, int rockets, boolean player) {
        return new PilotState("Some_One", true, false, 0, player, true, false, "minecraft:overworld", x, 400, 0, 0, 30, 20, 20, elytras, left, rockets, 1, "", "");
    }

    private static long time(String iso) { return Instant.parse(iso).toEpochMilli(); }

    @Test void countsWhatWasFlownAndUsed() throws IOException {
        Diary d = diary("UTC");
        long t = time("2026-12-30T10:00:00Z");
        d.tick(at(0, 20, 3, 64, false), t);
        d.tick(at(30, 18, 3, 63, false), t += 1000);
        d.tick(at(60, 432, 2, 63, false), t += 1000); // another elytra
        d.tick(at(90_000, 431, 2, 63, false), t += 1000); // a teleport
        d.tick(at(90_030, 431, 2, 63, true), t += 1000);
        d.tick(at(90_040, 100, 1, 0, true), t += 1000); // the player took things out
        d.tick(at(90_040, 100, 1, 0, false), t += 1000);
        d.tick(at(90_070, 100, 1, 0, false), t += 1000);
        Diary.Day day = d.today();
        assertEquals(8, day.seconds());
        assertEquals(90, day.blocks(), 1e-6);
        assertEquals(3, day.wear());
        assertEquals(1, day.elytras());
        assertEquals(1, day.rockets());
        d.left(t);
        assertEquals(1, d.today().left());
        assertTrue(told.isEmpty());
    }

    @Test void tellsOnceADayAndAfterBeingOff() throws IOException {
        Diary d = diary("Europe/Oslo");
        d.tick(at(0, 400, 3, 64, false), time("2026-12-30T18:59:58Z"));
        assertTrue(told.isEmpty());
        d.tick(at(30, 400, 3, 64, false), time("2026-12-30T19:00:00Z")); // 20:00 in Oslo
        assertEquals(1, told.size());
        d.tick(at(60, 400, 3, 64, false), time("2026-12-30T19:00:01Z"));
        d.save();
        disk.awaitDone();
        // Off for two days, and still only one more.
        Diary again = diary("Europe/Oslo");
        assertEquals(2, again.today().seconds());
        again.tick(at(60, 400, 3, 64, false), time("2027-01-02T10:00:00Z"));
        again.tick(at(60, 400, 3, 64, false), time("2027-01-02T10:00:01Z"));
        assertEquals(2, told.size());
        // Nothing flown is nothing to tell about.
        again.left(time("2027-01-02T20:00:00Z"));
        again.left(time("2027-01-03T20:00:00Z"));
        assertEquals(3, told.size());
    }

    @Test void theHourCanBeChosenOrOff() throws IOException {
        Diary d = diary("UTC");
        long t = time("2026-12-30T06:00:00Z");
        d.tick(at(0, 400, 3, 64, false), t);
        assertTrue(d.every(7, t).ok());
        d.tick(at(0, 400, 3, 64, false), t + HOUR);
        assertEquals(1, told.size());
        assertTrue(d.every(-1, t + HOUR).ok());
        d.tick(at(0, 400, 3, 64, false), t + 50 * HOUR);
        assertEquals(1, told.size());
        assertFalse(d.every(24, t).ok());
        assertFalse(d.every(-2, t).ok());
    }

    @Test void howLongTheElytrasLast() throws IOException {
        Diary d = diary("UTC");
        long t = time("2026-12-30T01:00:00Z");
        for (int i = 0; i < 7200; i++) d.tick(at(0, 300 - i / 720, 2, 64, false), t += 1000);
        PilotState s = at(0, 117, 2, 64, false);
        // 9 lost in two hours, and 100 + 415 left.
        assertEquals(515 / 9.0 * 7200, Diary.lasts(d.today(), s).orElseThrow(), 1);
        assertTrue(Diary.lasts(new Diary.Day(), s).isEmpty());
        assertTrue(Diary.lasts(null, s).isEmpty());
    }

    @Test void findsAreCountedFromThatDay() throws IOException {
        Diary d = diary("UTC");
        long t = time("2026-12-30T01:00:00Z");
        d.tick(at(0, 300, 2, 64, false), t);
        finds.add(new Finds.Find(t - 1, "minecraft:overworld", 0, 0, 0, "Stash", "", false));
        finds.add(new Finds.Find(t + 1, "minecraft:overworld", 0, 0, 0, "Big base", "", true));
        finds.add(new Finds.Find(t + 2, "minecraft:overworld", 0, 0, 0, "Trail ends", "", false));
        assertEquals(1, d.found(d.today(), t + 10));
    }

    @Test void aBrokenFileBeginsAgain() throws IOException {
        Files.writeString(folder.resolve("diary.json"), "{\"day\":");
        assertNull(diary("UTC").today());
    }
}
