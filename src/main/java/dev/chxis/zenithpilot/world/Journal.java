package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.core.WorldMap.Age;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * The ages found since the tiles were last written. After a crash our own chunks would otherwise come back from the
 * server's disk and look like someone's trail.
 */
final class Journal {
    private static final Logger LOG = LoggerFactory.getLogger("ZenithPilot");
    private static final Age[] AGES = Age.values();

    interface Reader { void look(String dimension, int x, int z, Age age, long time); }

    private final Path folder;
    private DataOutputStream out;
    private int number;
    private boolean complained;

    Journal(Path folder) { this.folder = folder; }

    /** Reads what a crash left behind. New looks go into a new file. */
    void replay(Reader to) {
        for (int old : numbers()) {
            number = Math.max(number, old);
            try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file(old))))) {
                while (in.available() > 0) {
                    String dimension = in.readUTF();
                    int x = in.readInt(), z = in.readInt(), age = in.readUnsignedByte();
                    long time = in.readLong();
                    if (age >= AGES.length || !dimension.equals(SavedWorldMap.dimension(dimension))) break;
                    to.look(dimension, x, z, AGES[age], time);
                }
            } catch (IOException e) {
                // The last look was only half written.
            }
        }
        number++;
    }

    void add(String dimension, int x, int z, Age age, long time) {
        try {
            if (out == null) {
                Files.createDirectories(folder);
                out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file(number))));
            }
            out.writeUTF(dimension);
            out.writeInt(x);
            out.writeInt(z);
            out.writeByte(age.ordinal());
            out.writeLong(time);
        } catch (IOException e) {
            complain(e);
        }
    }

    void flush() {
        try {
            if (out != null) out.flush();
        } catch (IOException e) {
            complain(e);
        }
    }

    /** @return the number to give to {@link #forget} when all looks up to now are in the tiles on disk */
    int next() {
        try {
            if (out != null) out.close();
        } catch (IOException e) {
            complain(e);
        }
        out = null;
        return number++;
    }

    void forget(int upTo) throws IOException {
        for (int old : numbers()) if (old <= upTo) Files.deleteIfExists(file(old));
    }

    private List<Integer> numbers() {
        if (!Files.isDirectory(folder)) return List.of();
        try (var files = Files.list(folder)) {
            return files.map(f -> f.getFileName().toString()).filter(n -> n.matches("journal-\\d{1,9}\\.bin"))
                .map(n -> Integer.parseInt(n.substring(8, n.length() - 4))).sorted().toList();
        } catch (IOException e) {
            complain(e);
            return List.of();
        }
    }

    private Path file(int number) { return folder.resolve("journal-" + number + ".bin"); }

    private void complain(IOException e) {
        if (!complained) LOG.warn("Can't write the map's journal. This is only said once: {}", e.toString());
        complained = true;
    }
}
