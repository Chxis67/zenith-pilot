package dev.chxis.zenithpilot.moment;

import dev.chxis.zenithpilot.core.Moment.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class RecordingTest {
    private static final Set<String> PLAYERS = Set.of("Some_One", "Stranger7");
    private static final int BEDROCK = 85, OBSIDIAN = 2400;

    @TempDir Path folder;
    private final Tape tape = new Tape();
    private final Ticks t = new Ticks();

    private static String text(Path file) throws IOException {
        try (var in = new GZIPInputStream(Files.newInputStream(file))) { return new String(in.readAllBytes(), StandardCharsets.UTF_8); }
    }

    private Recording of(Tape.Stretch s) { return Recording.of(s, PLAYERS, Set.of(BEDROCK), OBSIDIAN); }

    private Path write(Recording r) throws IOException {
        Path file = folder.resolve("one.gz");
        r.write(file);
        return file;
    }

    @Test void whatIsWrittenCanBeReadBack() throws IOException {
        t.monsters = List.of(new Tick.Near("ghast", 31.26, -45.04, 12.5, false), new Tick.Near("a player", 8, 90, 0, false));
        t.run(tape, 300);
        t.around = new Tick.Cube((int) Math.floor(t.x) - 3, 147, (int) Math.floor(t.z) - 3, new short[Tick.Cube.SIDE * Tick.Cube.SIDE * Tick.Cube.HIGH]);
        t.around.states()[5] = BEDROCK;
        t.around.states()[6] = 1;
        t.run(tape, 1);
        t.around = null;
        t.health = 11;
        t.run(tape, 20);
        tape.happened(Kind.LOGGED_OUT, "Logged out: health was low", t.time);
        t.run(tape, 3);
        var r = of(tape.leave());
        var back = Recording.read(write(r));

        assertEquals(r.facts(), back.facts());
        assertEquals(324, back.ticks().size());
        for (int i = 0; i < 324; i++) if (i != 300) assertEquals(r.ticks().get(i), back.ticks().get(i));
        assertEquals(Kind.LOGGED_OUT, back.facts().kind());
        assertEquals(List.of(0), back.facts().starts());
        assertEquals(List.of(Kind.DAMAGE, Kind.LOGGED_OUT), back.facts().events().stream().map(Recording.Event::kind).toList());
        assertEquals(List.of(301, 320), back.facts().events().stream().map(Recording.Event::tick).toList());

        var first = back.ticks().getFirst();
        assertEquals(0, first.time());
        assertTrue(first.x() >= 0 && first.x() < 16 && first.z() >= 0 && first.z() < 16, "from the corner of the chunk");
        assertEquals(150, first.y());
        assertEquals(1.5, back.ticks().get(1).x() - first.x(), 1e-3);
        assertEquals(50, back.ticks().get(1).time());
        assertEquals(3.5f, first.off());
        assertEquals(31.3, first.monsters().getFirst().blocks());
        var cube = back.ticks().get(300).around();
        assertEquals(OBSIDIAN, cube.states()[5]);
        assertEquals(1, cube.states()[6]);
        assertEquals((int) Math.floor(back.ticks().get(300).x()), cube.x() + 3, 2);
        assertNull(back.ticks().get(299).around());
    }

    @Test void neverTellsWhereItIsNotEvenAcrossAPortal() throws IOException {
        t.doing = "Going to X 51234, Z -76543 with Some_One";
        t.run(tape, 100);
        // The way from one side to the other would tell where both are, and so would the one from a death to spawn.
        t.world = "the_nether";
        t.x /= 8;
        t.z /= 8;
        t.run(tape, 100);
        t.world = "overworld";
        t.x = 3;
        t.z = -8;
        t.run(tape, 50);
        tape.happened(Kind.DISCONNECTED, "Lost the connection: Stranger7 kicked you at 51234.25, 150, -76543.75 from 203.0.113.7:25565", t.time);
        var r = of(tape.leave());
        assertEquals(List.of(0, 100, 200), r.facts().starts());
        for (Tick tick : r.ticks()) assertTrue(Math.abs(tick.x()) < 200 && Math.abs(tick.z()) < 200, () -> tick.x() + " " + tick.z());
        String all = text(write(r));
        for (String never : List.of("51234", "76543", "5123", "7654", "9567", "6404", "Some_One", "Stranger7", "203.0")) assertFalse(all.contains(never), never);
        assertTrue(all.contains("a player kicked you"), all.substring(0, 400));
    }

    @Test void aMoveBackIsNoNewPlace() {
        t.run(tape, 50);
        t.x -= 20;
        t.run(tape, 50);
        tape.happened(Kind.TOTEM, "A totem went off", t.time);
        assertEquals(List.of(0), of(tape.leave()).facts().starts());
    }

    @Test void textsLoseNamesAndPlacesButStayReadable() {
        for (String[] s : new String[][]{
            {"Stranger7 was 40 blocks away", "a player was 40 blocks away"},
            {"Landing, 32 blocks above the ground", "Landing, 32 blocks above the ground"},
            {"Stopping in the air for the portal, at Y 118", "Stopping in the air for the portal, at Y 118"},
            {"X: 12, Z: -7", "X: #, Z: #"},
            {"at 12 64 -7", "at #"},
            {"about 12,300 blocks from the mark", "about # blocks from the mark"},
            {"Connection reset: /10.1.2.3:25565", "Connection reset: an address"},
            {"[2001:db8::7]:25565 closed", "an address closed"},
            {"by 01234567-89ab-cdef-0123-456789abcdef", "by a player"},
            {"two\nlines", "two lines"},
            {"Stranger70 isn't one of them", "Stranger70 isn't one of them"},
            {null, ""},
        }) assertEquals(s[1], Plain.text(s[0], PLAYERS));
    }

    @Test void saysWhenItIsNoRecording() throws IOException {
        Path file = folder.resolve("bad.gz");
        for (String s : List.of("", "{}", "[1]", "no", "{\"version\":99,\"kind\":\"TOTEM\",\"text\":\"\",\"doing\":\"\"}")) {
            try (var out = new GZIPOutputStream(Files.newOutputStream(file))) { out.write(s.getBytes(StandardCharsets.UTF_8)); }
            assertThrows(IOException.class, () -> Recording.read(file), s);
            assertThrows(IOException.class, () -> Recording.moment(file), s);
        }
        Files.write(file, Arrays.copyOf(new byte[]{1, 2, 3}, 20));
        assertThrows(IOException.class, () -> Recording.read(file));
    }
}
