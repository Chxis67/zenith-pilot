package dev.chxis.zenithpilot.find;

import com.zenith.mc.block.Block;
import com.zenith.mc.block.BlockStatePropertyRegistry;
import com.zenith.mc.block.properties.ChestType;
import com.zenith.mc.block.properties.api.BlockStateProperties;
import dev.chxis.stashfinder.core.StashHit;
import dev.chxis.stashfinder.core.ChunkKey;
import dev.chxis.stashfinder.finder.ChunkFinder;
import dev.chxis.zenithpilot.core.Finds.Find;
import dev.chxis.zenithpilot.task.Disk;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.ChunkSection;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.GlobalPalette;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.Palette;
import org.geysermc.mcprotocollib.protocol.data.game.level.block.BlockEntityInfo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntFunction;

/** Looks for stashes and bases in chunks as they arrive. A chunk is read at once and judged on the disk thread. */
public final class StashFinder {
    private static final int MOST_RECENT = 4000;
    /** Chunks around a find. One reaches at most ten from its middle. */
    private static final int AROUND = 12;

    private final IntFunction<Block> blocks;
    private final Disk disk;
    private final ChunkFinder finder;
    private final FindLog log;
    /** Chunks with something in them, for what is around a find. Only on the disk thread. */
    private final Map<Long, ChunkFinder.Scanned> recent = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, ChunkFinder.Scanned> eldest) { return size() > MOST_RECENT; }
    };
    private String where = "";
    private final long started = System.currentTimeMillis();

    /**
     * @param states how many block states there are
     * @param found  hears about every find, and whether it is worth a closer look. Otherwise it is probably natural
     */
    public StashFinder(Path folder, int states, IntFunction<Block> blocks, FindLog log, BiConsumer<Find, Boolean> found, Consumer<String> skipped, Disk disk) {
        this.blocks = blocks;
        this.disk = disk;
        this.log = log;
        ChunkFinder.Memory memory = new ChunkFinder.Memory() {
            @Override public List<String> lines(String name) {
                Path file = file(name);
                try {
                    return Files.exists(file) ? Files.readAllLines(file) : List.of();
                } catch (IOException e) {
                    skipped.accept("Could not read " + file.getFileName() + ", so known places may be reported again: " + e);
                    return List.of();
                }
            }
            @Override public void add(String name, String line) { disk.append(file(name), line + "\n"); }
            private Path file(String name) { return folder.resolve(name + ".txt"); }
        };
        finder = new ChunkFinder(states, i -> {
            Block b = blocks.apply(i);
            return b == null ? null : b.name();
        }, memory, hit -> found.accept(log.add(hit), !hit.unsure()), skipped);
    }

    /** Call on the bot's thread, because later block changes are written into the same sections. */
    public void chunk(String server, String dimension, int x, int z, int minSection, ChunkSection[] sections, BlockEntityInfo[] entities) {
        ChunkFinder.Scanned scanned = finder.scan(new Received(x, z, minSection, sections, entities));
        long now = now();
        disk.run(() -> {
            finder.add(server, dimension, scanned, now);
            if (!where.equals(dimension)) recent.clear();
            where = dimension;
            long key = ChunkKey.of(x, z);
            recent.remove(key);
            if (!scanned.isEmpty()) recent.put(key, scanned);
        });
    }

    /**
     * It has flown around a find, so its notes get what was seen there.
     * @param whole all the way around
     * @param told  gets the find with its new notes, and only the new ones
     */
    public void wentAround(Find f, boolean whole, BiConsumer<Find, String> told) {
        disk.run(() -> {
            int cx = f.x() >> 4, cz = f.z() >> 4;
            String seen = where.equals(f.dimension()) ? ChunkFinder.total(recent.values().stream().filter(s -> Math.max(Math.abs(s.x() - cx), Math.abs(s.z() - cz)) <= AROUND).toList()) : "";
            // What came before a restart isn't known any more.
            String text = (whole ? "Flown around once" : "Flown around only partly") + (seen.isEmpty() ? "" : f.time() < started ? ". Within 200 blocks there is at least this: " + seen : ". Seen within 200 blocks: " + seen);
            Find now = log.note(f, text);
            if (now != null) told.accept(now, text);
        });
    }

    /** Once a second. */
    public void tick() { disk.run(() -> finder.report(now(), false)); }

    /** Judges what is left, when the account leaves or Zenith stops. */
    public void flush() { disk.run(() -> finder.report(now(), true)); }

    private static long now() { return System.nanoTime() / 1_000_000; }

    private final class Received implements ChunkFinder.Blocks {
        private final int x, z, minSection;
        private final ChunkSection[] sections;
        private final BlockEntityInfo[] entities;

        Received(int x, int z, int minSection, ChunkSection[] sections, BlockEntityInfo[] entities) {
            this.x = x;
            this.z = z;
            this.minSection = minSection;
            this.sections = sections;
            this.entities = entities;
        }

        @Override public int x() { return x; }
        @Override public int z() { return z; }
        @Override public int sections() { return sections.length; }
        @Override public int bottom(int section) { return (minSection + section) * 16; }
        @Override public int state(int section, int x, int y, int z) { return sections[section].getBlock(x, y, z); }

        @Override public int[] palette(int section) {
            if (sections[section] == null || sections[section].isBlockCountEmpty()) return new int[0];
            Palette palette = sections[section].getChunkData().getPalette();
            if (palette instanceof GlobalPalette) return null;
            int[] states = new int[palette.size()];
            for (int i = 0; i < states.length; i++) states[i] = palette.idToState(i);
            return states;
        }

        @Override public List<ChunkFinder.Box> containers() {
            List<ChunkFinder.Box> found = new ArrayList<>();
            for (BlockEntityInfo e : entities) {
                if (e == null || e.getType() == null) continue;
                // These are counted within the chunk.
                int bx = e.getX() & 15, bz = e.getZ() & 15;
                found.add(new ChunkFinder.Box(e.getType().name(), x * 16 + bx, e.getY(), z * 16 + bz, half(bx, e.getY(), bz)));
            }
            return found;
        }

        private boolean half(int bx, int y, int bz) {
            int section = (y >> 4) - minSection;
            if (section < 0 || section >= sections.length || sections[section] == null) return false;
            int state = sections[section].getBlock(bx, y & 15, bz);
            Block block = blocks.apply(state);
            if (block == null) return false;
            var properties = BlockStatePropertyRegistry.STATES.get(block.id());
            return properties != null && properties.hasProperty(BlockStateProperties.CHEST_TYPE)
                    && properties.getValue(BlockStateProperties.CHEST_TYPE, state - block.minStateId()) != ChestType.SINGLE;
        }
    }
}
