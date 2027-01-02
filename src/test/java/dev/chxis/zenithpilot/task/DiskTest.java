package dev.chxis.zenithpilot.task;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(60)
class DiskTest {
    private static final int MANY = 20_000;
    @TempDir Path folder;
    private final List<String> problems = new CopyOnWriteArrayList<>();
    private final Disk disk = new Disk((text, e) -> problems.add(text));
    private final CountDownLatch answers = new CountDownLatch(1);

    /** Nothing gets through until the disk answers again. */
    private void hang() {
        disk.run(() -> {
            try {
                answers.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    @Test void aHangingDiskDoesNotPileUpWork() {
        hang();
        AtomicInteger done = new AtomicInteger();
        for (int i = 0; i < MANY; i++) disk.run(done::incrementAndGet);
        assertEquals(1, problems.size(), problems.toString());
        answers.countDown();
        disk.awaitDone();
        assertEquals(Disk.MOST, done.get(), 1);
        // And then it goes on as always.
        disk.run(done::incrementAndGet);
        disk.awaitDone();
        assertEquals(Disk.MOST + 1, done.get(), 1);
        assertEquals(1, problems.size(), problems.toString());
    }

    @Test void onlyTheNewestOfAFileWaitsWhenItHangs() throws IOException {
        hang();
        AtomicInteger written = new AtomicInteger();
        for (int i = 0; i < MANY; i++) {
            String text = "" + i;
            disk.replace(folder.resolve("a.json"), () -> {
                written.incrementAndGet();
                return text;
            });
        }
        answers.countDown();
        disk.awaitDone();
        assertEquals(List.of(), problems);
        assertEquals("" + (MANY - 1), Files.readString(folder.resolve("a.json")));
        assertTrue(written.get() <= Disk.MANY, written + " times");
    }

    /** What the bot was told to do has to be right again when the disk is back. */
    @Test void aFileIsStillSavedWhenTooMuchWaits() throws IOException {
        hang();
        for (int i = 0; i < MANY; i++) disk.append(folder.resolve("b.txt"), i + "\n");
        disk.replace(folder.resolve("a.json"), () -> "old");
        disk.replace(folder.resolve("a.json"), () -> "new");
        answers.countDown();
        for (int i = 0; i < 10 && Files.notExists(folder.resolve("a.json")); i++) disk.awaitDone();
        assertEquals("new", Files.readString(folder.resolve("a.json")));
        List<String> lines = Files.readAllLines(folder.resolve("b.txt"));
        assertEquals(Disk.MOST, lines.size(), 1);
        for (int i = 0; i < lines.size(); i++) assertEquals("" + i, lines.get(i));
    }

    /** One file may have to be safe before the next one, and then it changes once more. */
    @Test void keepsTheOrderOtherwise() {
        hang();
        List<String> order = new CopyOnWriteArrayList<>();
        for (String s : List.of("a1", "b1", "a2", "b2")) disk.replace(folder.resolve(s.substring(0, 1)), () -> {
            order.add(s);
            return s;
        });
        answers.countDown();
        disk.awaitDone();
        assertEquals(List.of("a1", "b1", "a2", "b2"), order);
    }

    /** They come faster than the clock changes. */
    @Test void everyDamagedFileIsKept() throws IOException {
        Path file = folder.resolve("a.json");
        for (int i = 0; i < 50; i++) {
            Files.writeString(file, "" + i);
            disk.aside(file, false, "Damaged", null);
        }
        try (var files = Files.list(folder)) {
            assertEquals(50, files.count());
        }
        assertEquals(50, problems.size());
        assertTrue(problems.stream().noneMatch(p -> p.contains("couldn't")), problems.toString());
    }
}
