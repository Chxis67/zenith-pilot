package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.AtomicFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/** One thread for files and other slow work, so nothing waits on the bot's thread and writes keep their order. */
public final class Disk {
    /** With so many waiting the disk probably hangs. From the first on only the newest of each whole file waits, and from the second on nothing else is added. */
    static final int MANY = 1000, MOST = 5000;

    /** A whole file, where a newer one makes this one useless. */
    private record Whole(Path file, Runnable work) implements Runnable {
        @Override public void run() { work.run(); }
    }

    private volatile Thread own;
    private volatile boolean told;
    private final BlockingQueue<Runnable> waiting = new LinkedBlockingQueue<>();
    private final ExecutorService thread = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, waiting, r -> {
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
        String name = file.getFileName() + ".damaged-" + System.currentTimeMillis();
        Path to = file.resolveSibling(name);
        // Two in the same millisecond would get the same name.
        for (int i = 2; Files.exists(to) && i < 1000; i++) to = file.resolveSibling(name + "-" + i);
        try {
            if (copy) Files.copy(file, to);
            else Files.move(file, to);
            problem.accept(why + ". The file is kept as " + to.getFileName(), e);
        } catch (IOException | RuntimeException again) {
            problem.accept(why + ", and the file couldn't be put aside", again);
        }
    }

    /** At once when asked by other work here, so what belongs together is done together. Never waits, and is left out when far too much does. */
    public void run(Runnable work) {
        if (Thread.currentThread() == own) safely(work);
        else if (waiting.size() < MOST) thread.execute(() -> safely(work));
        else if (!told) {
            told = true;
            problem.accept("The disk doesn't answer. Until it does, new finds and notes are lost", null);
        }
    }

    private void safely(Runnable work) {
        try {
            work.run();
        } catch (Throwable e) {
            problem.accept("Background work failed", e);
        }
        if (told && waiting.isEmpty()) told = false;
    }

    /** @param text asked for when it is written, so the file always gets the newest */
    public void replace(Path file, Supplier<String> text) {
        Runnable work = () -> {
            try {
                AtomicFile.write(file, text.get());
            } catch (IOException e) {
                problem.accept("Could not save " + file.getFileName(), e);
            }
        };
        if (Thread.currentThread() == own) {
            safely(work);
            return;
        }
        // Not sooner, because the order can matter when Java stops in between.
        if (waiting.size() >= MANY) waiting.removeIf(w -> w instanceof Whole old && old.file.equals(file));
        thread.execute(new Whole(file, () -> safely(work)));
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
