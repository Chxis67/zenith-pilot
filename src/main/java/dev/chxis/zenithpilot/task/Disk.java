package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.AtomicFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/** One thread for files and other slow work, so nothing waits on the bot's thread and writes keep their order. */
public final class Disk {
    private volatile Thread own;
    private final ExecutorService thread = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Zenith Pilot files");
        t.setDaemon(true);
        own = t;
        return t;
    });
    private final BiConsumer<String, Throwable> problem;

    public Disk(BiConsumer<String, Throwable> problem) { this.problem = problem; }

    void problem(String text, Throwable e) { problem.accept(text, e); }

    /** Puts a file that can't be read aside, so nothing in it is lost. @param copy the file itself stays too */
    void aside(Path file, boolean copy, String why, Exception e) {
        Path to = file.resolveSibling(file.getFileName() + ".damaged-" + System.currentTimeMillis());
        try {
            if (copy) Files.copy(file, to);
            else Files.move(file, to);
            problem.accept(why + ". The file is kept as " + to.getFileName(), e);
        } catch (IOException | RuntimeException again) {
            problem.accept(why + ", and the file couldn't be put aside", again);
        }
    }

    /** At once when asked by other work here, so what belongs together is done together. */
    public void run(Runnable work) {
        if (Thread.currentThread() == own) safely(work);
        else thread.execute(() -> safely(work));
    }

    private void safely(Runnable work) {
        try {
            work.run();
        } catch (Throwable e) {
            problem.accept("Background work failed", e);
        }
    }

    /** @param text asked for when it is written, so the file always gets the newest */
    public void replace(Path file, Supplier<String> text) {
        run(() -> {
            try {
                AtomicFile.write(file, text.get());
            } catch (IOException e) {
                problem.accept("Could not save " + file.getFileName(), e);
            }
        });
    }

    public void append(Path file, String text) {
        run(() -> {
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, text, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                problem.accept("Could not write to " + file.getFileName(), e);
            }
        });
    }

    /** Waits briefly for what was asked for until now, for tests and shutdown. */
    public void awaitDone() {
        try {
            thread.submit(() -> { }).get(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            problem.accept("The last files may not be written", e);
        }
    }
}
