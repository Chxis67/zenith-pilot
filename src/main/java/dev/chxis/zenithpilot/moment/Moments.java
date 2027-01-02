package dev.chxis.zenithpilot.moment;

import dev.chxis.zenithpilot.core.Moment;
import dev.chxis.zenithpilot.task.Disk;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** The recordings in their folder. All work with files is done on a thread of its own. */
public final class Moments {
    static final int FILES = 200;
    static final long BYTES = 10_000_000;
    private static final String END = ".gz";
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss");

    private final Path folder;
    private final int files;
    private final long bytes;
    private final Consumer<Moment> news;
    private final Once problem;
    private final Disk disk;
    private volatile List<Moment> all = List.of();

    /** Tells the first problem, and no other after that. */
    public static final class Once implements BiConsumer<String, Throwable> {
        private final BiConsumer<String, Throwable> to;
        private final java.util.concurrent.atomic.AtomicBoolean told = new java.util.concurrent.atomic.AtomicBoolean();
        public Once(BiConsumer<String, Throwable> to) { this.to = to; }
        @Override public void accept(String text, Throwable e) { if (told.compareAndSet(false, true)) to.accept(text, e); }
    }

    /** @param news told about each new one, on the thread for files */
    public Moments(Path folder, Once problem, Consumer<Moment> news) { this(folder, problem, news, FILES, BYTES); }
    Moments(Path folder, Once problem, Consumer<Moment> news, int files, long bytes) {
        this.folder = folder;
        this.problem = problem;
        this.news = news;
        this.files = files;
        this.bytes = bytes;
        disk = new Disk(problem);
        disk.run(this::load);
    }

    /** The newest first. */
    public List<Moment> all() { return all; }

    /** Returns at once. @param players see {@link Recording#of}, and bedrock too */
    public void save(Tape.Stretch s, Set<String> players, Set<Integer> bedrock, int instead) {
        disk.run(() -> {
            try {
                write(Recording.of(s, players, bedrock, instead));
            } catch (IOException e) {
                problem.accept("A bad moment couldn't be written down", e);
            }
        });
    }

    private void write(Recording r) throws IOException {
        Files.createDirectories(folder);
        String name = Instant.ofEpochMilli(r.facts().time()).atZone(ZoneId.systemDefault()).format(NAME) + " " + r.facts().kind().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        String file = name + END;
        for (int n = 2; Files.exists(folder.resolve(file)); n++) file = name + " " + n + END;
        Path temp = folder.resolve("new.tmp");
        r.write(temp);
        Files.move(temp, folder.resolve(file), StandardCopyOption.REPLACE_EXISTING);
        var next = new ArrayList<>(all);
        var moment = r.moment(file);
        next.addFirst(moment);
        all = List.copyOf(next);
        tidy(file);
        news.accept(moment);
    }

    /** The oldest go when there are too many, or when they take too much room. */
    private void tidy(String keep) throws IOException {
        var there = list();
        long size = 0;
        for (Path p : there) size += Files.size(p);
        int count = there.size();
        for (Path p : there) {
            if (count <= files && size <= bytes) return;
            String name = p.getFileName().toString();
            if (name.equals(keep)) continue;
            size -= Files.size(p);
            count--;
            Files.delete(p);
            all = all.stream().filter(m -> !m.file().equals(name)).toList();
        }
    }

    /** The oldest first. The names begin with the time. */
    private List<Path> list() throws IOException {
        if (!Files.isDirectory(folder)) return List.of();
        try (var files = Files.list(folder)) {
            return files.filter(p -> p.getFileName().toString().endsWith(END)).sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
        }
    }

    private void load() {
        var found = new ArrayList<Moment>();
        try {
            for (Path p : list()) {
                try {
                    found.add(Recording.moment(p));
                } catch (IOException e) {
                    problem.accept("A recording of a bad moment can't be read", e);
                }
            }
        } catch (IOException e) {
            problem.accept("The recordings of bad moments can't be read", e);
        }
        found.sort(Comparator.comparingLong(Moment::time).reversed());
        all = List.copyOf(found);
    }

    /** For tests and the shutdown. */
    public void awaitDone() { disk.awaitDone(); }
}
