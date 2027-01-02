package dev.chxis.zenithpilot.moment;

import dev.chxis.zenithpilot.core.Moment;
import dev.chxis.zenithpilot.core.Moment.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MomentsTest {
    @TempDir Path folder;
    private final List<String> problems = Collections.synchronizedList(new ArrayList<>()), news = Collections.synchronizedList(new ArrayList<>());
    private final Ticks t = new Ticks();

    private Moments open(Path at, int files, long bytes) { return new Moments(at, new Moments.Once((text, e) -> problems.add(text)), m -> news.add(m.words()), files, bytes); }

    private Tape.Stretch one(String text) {
        var tape = new Tape();
        t.run(tape, 200);
        tape.happened(Kind.FAILED, text, t.time);
        return tape.leave();
    }

    private void save(Moments m, String text) { m.save(one(text), Set.of(), Set.of(), 0); }
    private static List<String> texts(Moments m) { return m.all().stream().map(Moment::text).toList(); }
    private List<String> files() throws IOException {
        try (var all = Files.list(folder)) { return all.map(p -> p.getFileName().toString()).sorted().toList(); }
    }

    @Test void theNewestComesFirstAlsoAfterARestart() throws IOException {
        var m = open(folder, 10, 1_000_000);
        for (String s : List.of("one", "two", "three")) save(m, s);
        m.awaitDone();
        assertEquals(List.of("three", "two", "one"), texts(m));
        assertEquals("one. At that time: Gliding down.", news.getFirst());
        assertEquals(3, files().size());
        assertTrue(files().getFirst().matches("\\d{4}-\\d\\d-\\d\\d \\d\\d\\.\\d\\d\\.\\d\\d failed\\.gz"), files()::toString);
        Files.writeString(folder.resolve("2020-01-01 00.00.00 failed.gz"), "broken");
        var again = open(folder, 10, 1_000_000);
        again.awaitDone();
        assertEquals(m.all(), again.all());
        assertEquals(1, problems.size());
    }

    @Test void theOldestGoWhenThereAreTooMany() throws IOException {
        var m = open(folder, 3, 1_000_000);
        for (int i = 0; i < 7; i++) save(m, "number " + i);
        m.awaitDone();
        assertEquals(List.of("number 6", "number 5", "number 4"), texts(m));
        assertEquals(3, files().size());
        assertEquals(List.of(), problems);
    }

    @Test void theOldestGoWhenTheyAreTooLarge() throws IOException {
        var m = open(folder, 100, 1);
        save(m, "first");
        save(m, "second");
        m.awaitDone();
        assertEquals(List.of("second"), texts(m));
        assertEquals(1, files().size());
    }

    @Test void twoInTheSameSecondAreBothKept() {
        var m = open(folder, 10, 1_000_000);
        var s = one("same");
        m.save(s, Set.of(), Set.of(), 0);
        m.save(s, Set.of(), Set.of(), 0);
        m.awaitDone();
        assertEquals(2, m.all().stream().map(Moment::file).distinct().count());
    }

    @Test void aFolderThatCantBeWrittenIsToldOnce() throws IOException {
        Path file = Files.writeString(folder.resolve("a file"), "");
        var m = open(file, 10, 1_000_000);
        for (int i = 0; i < 5; i++) save(m, "one");
        m.awaitDone();
        assertEquals(1, problems.size());
        assertEquals(List.of(), m.all());
    }
}
