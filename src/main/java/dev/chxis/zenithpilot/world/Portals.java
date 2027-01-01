package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.task.Disk;
import dev.chxis.zenithpilot.world.PortalFile.Seen;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.ChunkSection;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.GlobalPalette;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.Palette;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** The chunks with a nether portal that this account knows, and how to find one in a chunk. */
public final class Portals {
    /** A file with more old lines than this is written again at the start. */
    private static final int UNTIDY = 2000;

    /** @param x    of the chunk
     *  @param seen the second it was first seen */
    public record Portal(int x, int z, long seen) { }

    private final Path file;
    private final Disk disk;
    private final PortalFile known;

    public Portals(Path folder, Disk disk, Consumer<String> problem) {
        file = folder.resolve(PortalFile.NAME);
        this.disk = disk;
        PortalFile read;
        try {
            read = PortalFile.read(file);
            if (read.damaged > 0) problem.accept(read.damaged + " lines of " + file.getFileName() + " can't be read and are left out");
            // Also because the next line would otherwise be added to half a line.
            if (read.damaged > 0 || read.replaced > UNTIDY) {
                String tidy = read.text();
                disk.replace(file, () -> tidy);
            }
        } catch (IOException | RuntimeException e) {
            problem.accept("The nether portals seen until now can't be read: " + e);
            read = new PortalFile();
        }
        known = read;
    }

    /**
     * Whether a chunk has a nether portal at any height, or null when it can't be told because not all of it is here.
     * The lists of block types rule out nearly every section, and only the rest is looked through block by block.
     *
     * @param whole how many sections a chunk has in this dimension
     */
    static Boolean in(ChunkSection[] sections, int whole, BlockFacts facts) {
        boolean all = sections.length >= whole, any = false;
        for (ChunkSection section : sections) {
            if (section == null) {
                all = false;
                continue;
            }
            if (section.isBlockCountEmpty()) continue;
            any = true;
            if (mayHave(section.getChunkData().getPalette(), facts) && has(section, facts)) return true;
        }
        // Nothing but air is more likely a chunk that wasn't sent properly.
        return all && any ? false : null;
    }

    private static boolean mayHave(Palette palette, BlockFacts facts) {
        if (palette instanceof GlobalPalette) return true;
        for (int i = 0; i < palette.size(); i++) if (facts.is(palette.idToState(i), BlockFacts.PORTAL)) return true;
        return false;
    }

    /** The list can still have a block that is no longer there. */
    private static boolean has(ChunkSection section, BlockFacts facts) {
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) if (facts.is(section.getBlock(x, y, z), BlockFacts.PORTAL)) return true;
        return false;
    }

    /** On one thread only. Writes a line when something is new.
     *  @param time in milliseconds */
    void saw(String dimension, int x, int z, boolean portal, long time) {
        Map<Long, Seen> chunks = known.all.get(dimension);
        if (chunks == null || !PortalFile.isInWorld(x, z)) return;
        long at = PortalFile.at(x, z);
        Seen was = chunks.get(at);
        if (portal == (was != null && was.stands())) return;
        Seen now = portal ? new Seen(time / 1000, 0) : new Seen(was.first(), time / 1000);
        chunks.put(at, now);
        disk.append(file, PortalFile.line(dimension, at, now));
    }

    /** Waits until all of it is on the disk, when Java stops. */
    public void finish() { disk.awaitDone(); }

    /**
     * The portals in a box of blocks. From far away only the first one seen in each square, which gets bigger until
     * there aren't too many. The squares don't move with the box, so the same ones stay.
     *
     * @param apart how many blocks a square should have at least
     */
    public List<Portal> in(String dimension, double west, double north, double east, double south, double apart, int most) {
        Collection<Portal> found = new ArrayList<>();
        known.all.getOrDefault(dimension, Map.of()).forEach((at, seen) -> {
            int x = PortalFile.x(at), z = PortalFile.z(at);
            if (seen.stands() && x * 16.0 + 16 > west && x * 16.0 < east && z * 16.0 + 16 > north && z * 16.0 < south) found.add(new Portal(x, z, seen.first()));
        });
        int shift = 0;
        while (shift < 22 && 16L << shift < apart) shift++;
        for (Collection<Portal> left = found; ; shift++) {
            if (shift > 0) left = thin(left, shift);
            if (left.size() <= most || shift >= 22) return left.stream().limit(most).toList();
        }
    }

    private static Collection<Portal> thin(Collection<Portal> all, int shift) {
        Map<Long, Portal> first = new HashMap<>();
        for (Portal p : all) first.merge(PortalFile.at(p.x >> shift, p.z >> shift), p, (a, b) -> a.seen != b.seen ? a.seen < b.seen ? a : b : PortalFile.at(a.x, a.z) < PortalFile.at(b.x, b.z) ? a : b);
        return first.values();
    }
}
