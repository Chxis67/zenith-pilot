package dev.chxis.zenithpilot.find;

import com.zenith.mc.block.Block;
import com.zenith.mc.block.BlockRegistry;
import com.zenith.mc.block.BlockStatePropertyRegistry;
import com.zenith.mc.block.properties.ChestType;
import com.zenith.mc.block.properties.api.BlockStateProperties;
import dev.chxis.zenithpilot.core.Finds.Find;
import dev.chxis.zenithpilot.task.Disk;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.BitStorage;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.ChunkSection;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.DataPalette;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.PalettedWorldState;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.GlobalPalette;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.PaletteType;
import org.geysermc.mcprotocollib.protocol.data.game.level.block.BlockEntityInfo;
import org.geysermc.mcprotocollib.protocol.data.game.level.block.BlockEntityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** With real chunk sections and Zenith's own block list. */
class StashFinderTest {
    private static final Block[] BY_STATE = new Block[BlockRegistry.REGISTRY.getIdMap().values().stream().mapToInt(Block::maxStateId).max().orElseThrow() + 1];
    static {
        for (Block b : BlockRegistry.REGISTRY.getIdMap().values()) for (int i = b.minStateId(); i <= b.maxStateId(); i++) BY_STATE[i] = b;
    }

    @TempDir Path folder;
    private final List<Throwable> problems = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final Disk disk = new Disk((text, e) -> problems.add(e));
    private final List<Find> found = new ArrayList<>();
    private final List<Find> natural = new ArrayList<>();
    private final List<String> skipped = new ArrayList<>();
    private FindLog log;

    @AfterEach void written() {
        disk.awaitDone();
        problems.forEach(Throwable::printStackTrace);
        assertEquals(List.of(), problems);
    }

    private StashFinder finder() throws IOException {
        disk.awaitDone();
        log = new FindLog(folder, disk);
        return new StashFinder(folder, BY_STATE.length, i -> BY_STATE[i], log, (f, look) -> (look ? found : natural).add(f), skipped::add, disk);
    }

    private static final class Chunk {
        final int x, z;
        final ChunkSection[] sections = new ChunkSection[24];
        final List<BlockEntityInfo> entities = new ArrayList<>();

        Chunk(int x, int z) {
            this.x = x;
            this.z = z;
            for (int i = 0; i < 24; i++) sections[i] = new ChunkSection(new PalettedWorldState(24, BY_STATE.length, 0, 64, 0));
        }
        Chunk set(int bx, int y, int bz, int state) {
            sections[(y >> 4) + 4].setBlock(bx, y & 15, bz, state);
            return this;
        }
        Chunk block(int n, int y, Block b) {
            for (int i = 0; i < n; i++) set(i % 16, y + i / 256, i / 16 % 16, b.minStateId());
            return this;
        }
        Chunk box(int n, int y, Block b, int state, BlockEntityType type) {
            for (int i = 0; i < n; i++) {
                set(i % 16, y, i / 16, state);
                entities.add(new BlockEntityInfo(i % 16, y, i / 16, type, null));
            }
            return this;
        }
        void send(StashFinder f) { f.chunk("example.org", "minecraft:overworld", x, z, -4, sections, entities.toArray(BlockEntityInfo[]::new)); }
    }

    private static int chest(ChestType type) {
        Block b = BlockRegistry.CHEST;
        for (int i = b.minStateId(); i <= b.maxStateId(); i++) {
            if (BlockStatePropertyRegistry.STATES.get(b.id()).getValue(BlockStateProperties.CHEST_TYPE, i - b.minStateId()) == type) return i;
        }
        throw new AssertionError();
    }

    @Test void aBigStashIsLoggedOnceEvenAfterARestart() throws IOException {
        StashFinder f = finder();
        new Chunk(-5, 7).box(100, 40, BlockRegistry.CHEST, chest(ChestType.SINGLE), BlockEntityType.CHEST).send(f);
        f.flush();
        disk.awaitDone();
        assertEquals(1, found.size());
        Find find = found.getFirst();
        assertTrue(find.big());
        assertEquals("Big stash", find.title());
        assertTrue(find.x() >= -80 && find.x() < -64 && find.z() >= 112 && find.z() < 128 && find.y() == 40, find.toString());
        assertTrue(find.why().startsWith("chests: 100"), find.why());
        assertTrue(Files.readString(folder.resolve("finds.txt")).contains("Stash (big)"));
        assertEquals(80, find.score());
        assertTrue(find.why().endsWith("Called a stash, because it is mostly storage. Score 80 of 100 (enough storage 50, three times the limit 30)"), find.why());

        f = finder();
        assertEquals(List.of(find), log.all());
        new Chunk(-5, 7).box(100, 40, BlockRegistry.CHEST, chest(ChestType.SINGLE), BlockEntityType.CHEST).send(f);
        f.flush();
        disk.awaitDone();
        assertEquals(1, found.size());
    }

    @Test void aRoundAddsToTheNotes() throws IOException {
        StashFinder f = finder();
        new Chunk(-5, 7).box(100, 40, BlockRegistry.CHEST, chest(ChestType.SINGLE), BlockEntityType.CHEST).send(f);
        f.flush();
        disk.awaitDone();
        Find find = found.getFirst();
        // What it sees on the round: more chests, a beacon, too little obsidian to mean anything, the first chunk again, and something far away.
        new Chunk(-5, 7).box(100, 40, BlockRegistry.CHEST, chest(ChestType.SINGLE), BlockEntityType.CHEST).send(f);
        new Chunk(4, 2).box(20, 40, BlockRegistry.CHEST, chest(ChestType.SINGLE), BlockEntityType.CHEST).block(40, 70, BlockRegistry.STONE).block(1, 70, BlockRegistry.BEACON).send(f);
        new Chunk(12, 7).box(20, 40, BlockRegistry.CHEST, chest(ChestType.SINGLE), BlockEntityType.CHEST).send(f);
        List<String> told = new ArrayList<>();
        f.wentAround(find, true, (now, text) -> told.add(now.title() + ": " + text));
        disk.awaitDone();
        assertEquals(List.of("Big stash: Flown around once. Seen within 200 blocks: chests: 120, beacons: 1"), told);
        // In the same place of the list, also after a restart.
        finder();
        assertEquals(1, log.all().size());
        assertEquals(find.why() + ". Flown around once. Seen within 200 blocks: chests: 120, beacons: 1", log.all().getFirst().why());
        assertEquals(find.time(), log.all().getFirst().time());
        assertEquals(80, log.all().getFirst().score());
        f = finder();
        new Chunk(4, 2).box(20, 40, BlockRegistry.CHEST, chest(ChestType.SINGLE), BlockEntityType.CHEST).send(f);
        f.wentAround(log.all().getFirst(), false, (now, text) -> told.add(text));
        disk.awaitDone();
        assertEquals("Flown around only partly. Within 200 blocks there is at least this: chests: 20", told.getLast());
        f.wentAround(new Find(1, "minecraft:overworld", 1, 2, 3, "Stash", "", false), true, (now, text) -> fail());
        disk.awaitDone();
        assertTrue(Files.readString(folder.resolve("finds.txt")).contains("Flown around once"));
    }

    @Test void aFewChestsAreNothing() throws IOException {
        StashFinder f = finder();
        new Chunk(0, 0).box(10, 60, BlockRegistry.CHEST, chest(ChestType.SINGLE), BlockEntityType.CHEST).send(f);
        f.flush();
        disk.awaitDone();
        assertTrue(found.isEmpty());
    }

    private static Chunk mineshaft(ChestType type) {
        return new Chunk(3, 3).block(30, 20, BlockRegistry.RAIL).block(30, 21, BlockRegistry.COBWEB).block(30, 22, BlockRegistry.OAK_PLANKS)
                .block(30, 23, BlockRegistry.OAK_FENCE).box(24, 24, BlockRegistry.CHEST, chest(type), BlockEntityType.CHEST);
    }

    private static Chunk village() {
        return new Chunk(3, 3).block(1, 60, BlockRegistry.BELL).block(40, 61, BlockRegistry.DIRT_PATH).block(200, 62, BlockRegistry.FARMLAND)
                .block(5, 63, BlockRegistry.WHITE_BED).box(15, 64, BlockRegistry.CHEST, chest(ChestType.SINGLE), BlockEntityType.CHEST)
                .box(12, 65, BlockRegistry.BARREL, BlockRegistry.BARREL.minStateId(), BlockEntityType.BARREL);
    }

    @Test void naturalStructuresAreSkippedButNotStashesInThem() throws IOException {
        StashFinder f = finder();
        village().send(f);
        f.flush();
        disk.awaitDone();
        assertTrue(found.isEmpty(), found.toString());
        assertTrue(skipped.getFirst().contains("village"), skipped.toString());

        // No mineshaft makes double chests.
        f = finder();
        mineshaft(ChestType.LEFT).send(f);
        f.flush();
        disk.awaitDone();
        assertEquals(1, found.size());
        assertTrue(found.getFirst().why().contains("12 double chests"), found.getFirst().why());
        assertTrue(natural.isEmpty());
    }

    @Test void basesAreFoundInAnyPalette() throws IOException {
        StashFinder f = finder();
        Chunk c = new Chunk(-1, -1);
        // The way a section with very many kinds of blocks arrives: without a palette of its own.
        PalettedWorldState world = new PalettedWorldState(24, BY_STATE.length, 0, 64, 0);
        c.sections[6] = new ChunkSection(0, new DataPalette(GlobalPalette.INSTANCE, new BitStorage(15, 4096), PaletteType.BLOCK_STATE, world), DataPalette.createForBiome(world));
        for (int i = 0; i < 600; i++) c.set(i % 16, 32 + i / 256, i / 16 % 16, BlockRegistry.STONE.minStateId());
        c.set(3, 40, 4, BlockRegistry.BEACON.minStateId());
        c.send(f);
        f.flush();
        disk.awaitDone();
        assertEquals(1, found.size());
        assertTrue(found.getFirst().title().equals("Unknown build"), found.toString());
        assertTrue(found.getFirst().why().contains("beacons: 1"), found.getFirst().why());
    }

    @Test void whatIsProbablyNaturalIsOnlyListed() throws IOException {
        StashFinder f = finder();
        mineshaft(ChestType.SINGLE).send(f);
        f.flush();
        disk.awaitDone();
        // 24 chests are enough for a limit by themselves, so this one counts.
        assertEquals("Stash 30", found.getFirst().title() + " " + found.getFirst().score());
        assertFalse(found.getFirst().isSure(new dev.chxis.zenithpilot.Config().finds.discordFrom));

        found.clear();
        // A few more than a village has.
        Chunk c = new Chunk(90, 90).block(1, 60, BlockRegistry.BELL).block(40, 61, BlockRegistry.DIRT_PATH).block(200, 62, BlockRegistry.FARMLAND)
                .block(5, 63, BlockRegistry.WHITE_BED).box(25, 64, BlockRegistry.CHEST, chest(ChestType.SINGLE), BlockEntityType.CHEST);
        c.send(f);
        f.flush();
        disk.awaitDone();
        assertTrue(found.isEmpty(), found.toString());
        assertEquals(1, natural.size());
        assertEquals("Maybe a stash 20 false", natural.getFirst().title() + " " + natural.getFirst().score() + " " + natural.getFirst().big());
        // Also after a restart, and it isn't listed twice.
        f = finder();
        assertEquals(natural.getFirst(), log.all().getLast());
        c.send(f);
        f.flush();
        disk.awaitDone();
        assertEquals(2, log.all().size());
    }

    @Test void findsFromBeforeScoresStillLoad() throws IOException {
        Files.writeString(folder.resolve("finds.jsonl"), """
                {"time":5,"dimension":"minecraft:overworld","x":1,"y":2,"z":3,"title":"Big base","why":"beacons: 9","big":true}
                {"time":6,"dimension":"minecraft:overworld","x":1,"y":2,"z":3,"title":"Trail ended","why":"","big":false}
                """);
        finder();
        assertEquals(List.of(new Find(5, "minecraft:overworld", 1, 2, 3, "Big base", "beacons: 9", true), new Find(6, "minecraft:overworld", 1, 2, 3, "Trail ended", "", false)), log.all());
        // They were all told before.
        assertTrue(log.all().getFirst().isSure(100));
    }

    @Test void aLineCutShortIsLeftOut() throws IOException {
        finder();
        log.add(new Find(5, "minecraft:overworld", 1, 2, 3, "Trail ended", "", false));
        disk.append(folder.resolve("finds.jsonl"), "{\"time\":5,\"dimen");
        finder();
        assertEquals(1, log.all().size());
    }
}
