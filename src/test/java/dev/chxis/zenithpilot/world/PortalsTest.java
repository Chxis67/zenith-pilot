package dev.chxis.zenithpilot.world;

import com.zenith.mc.block.BlockRegistry;
import com.zenith.mc.dimension.DimensionRegistry;
import com.zenith.network.codec.PacketHandlerStateCodec;
import com.viaversion.nbt.mini.MNBT;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.WorldMap.Age;
import dev.chxis.zenithpilot.task.Disk;
import dev.chxis.zenithpilot.world.PortalFile.Seen;
import dev.chxis.zenithpilot.world.Portals.Portal;
import net.kyori.adventure.key.Key;
import org.geysermc.mcprotocollib.network.Session;
import org.geysermc.mcprotocollib.protocol.data.ProtocolState;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.ChunkSection;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.GameMode;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.PlayerSpawnInfo;
import org.geysermc.mcprotocollib.protocol.data.game.level.LightUpdateData;
import org.geysermc.mcprotocollib.protocol.data.game.level.block.BlockChangeEntry;
import org.geysermc.mcprotocollib.protocol.data.game.level.block.BlockEntityInfo;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundRespawnPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundBlockUpdatePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundLevelChunkWithLightPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundSectionBlocksUpdatePacket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static dev.chxis.zenithpilot.world.FakeChunk.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortalsTest {
    private static final long NOW = 1_760_000_000_000L;
    private static final int GATE = 10;
    @TempDir Path folder;
    private final List<String> problems = new ArrayList<>();
    private final Disk disk = new Disk((text, e) -> problems.add(text + e));

    private Portals open() { return new Portals(folder, disk, problems::add); }
    private Path file() { return folder.resolve("portals.txt"); }
    private String text() throws IOException {
        disk.awaitDone();
        return Files.exists(file()) ? Files.readString(file()) : "";
    }
    private static List<Portal> all(Portals p, String dimension) { return p.in(dimension, -3e7, -3e7, 3e7, 3e7, 0, 100_000); }

    // In a chunk

    private static BlockFacts facts() {
        BlockFacts f = FakeChunk.facts();
        f.set(GATE, "nether_portal", 24, false, false);
        return f;
    }

    private static ChunkSection[] chunk(int sections, int at) {
        return make(sections, false, WASTES, (x, y, z) -> y == at && x == 3 && z == 15 ? GATE : y < 40 ? NETHERRACK : AIR);
    }

    @Test void findsOneAtAnyHeight() {
        for (int y : new int[]{0, 17, 39, 200, 255, 383}) assertEquals(true, Portals.in(chunk(24, y), 24, facts()), "at " + y);
        assertEquals(false, Portals.in(chunk(24, -1), 24, facts()));
    }

    @Test void onlyAWholeChunkSaysThereIsNone() {
        assertNull(Portals.in(chunk(16, -1), 24, facts()), "too low");
        ChunkSection[] hole = chunk(16, -1);
        hole[9] = null;
        assertNull(Portals.in(hole, 16, facts()));
        assertNull(Portals.in(make(16, false, WASTES, (x, y, z) -> AIR), 16, facts()), "only air");
        ChunkSection[] rest = chunk(16, 20);
        rest[9] = null;
        assertEquals(true, Portals.in(rest, 16, facts()), "one that is there is there");
    }

    @Test void aNameInTheListIsNotABlock() {
        ChunkSection[] chunk = chunk(16, 20);
        chunk[1].setBlock(3, 4, 15, AIR);
        assertEquals(false, Portals.in(chunk, 16, facts()));
    }

    /** Else a portal would never go again. */
    @Test void zenithKnowsHowHighTheWorldsAre() {
        assertEquals(24, DimensionRegistry.OVERWORLD.get().sectionCount());
        assertEquals(16, DimensionRegistry.THE_NETHER.get().sectionCount());
        assertEquals(16, DimensionRegistry.THE_END.get().sectionCount());
    }

    // On the disk

    @Test void comeAndGoAndStayAfterARestart() throws IOException {
        Portals p = open();
        p.saw("the_nether", -5, 7, true, NOW);
        p.saw("the_nether", -5, 7, true, NOW + 60_000);
        p.saw("overworld", 1, 2, false, NOW);
        p.saw("overworld", 3, 4, true, NOW);
        p.saw("overworld", 3, 4, false, NOW + 9000);
        p.saw("the_moon", 3, 4, true, NOW);
        assertEquals("n -5 7 1760000000\no 3 4 1760000000\no 3 4 1760000000 1760000009\n", text());
        Portals again = open();
        assertEquals(List.of(new Portal(-5, 7, NOW / 1000)), all(again, "the_nether"));
        assertEquals(List.of(), all(again, "overworld"));
        again.saw("overworld", 3, 4, true, NOW + 20_000);
        disk.awaitDone();
        assertEquals(List.of(new Portal(3, 4, NOW / 1000 + 20)), all(open(), "overworld"));
        assertEquals(List.of(), problems);
    }

    @Test void aDamagedFileLosesOnlyItsBadLines() throws IOException {
        Files.write(file(), "o 1 2 1700000000\n\u0000\u00ff\u00fe garbage\nn 99999999999 1 5\nn 90000000 1 5\nx 1 1 1\nn 1\nn 8 9 1700000001\nn 4 4 17000".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        Portals p = open();
        assertEquals(1, problems.size());
        assertEquals(List.of(new Portal(1, 2, 1_700_000_000)), all(p, "overworld"));
        assertEquals(List.of(new Portal(8, 9, 1_700_000_001)), all(p, "the_nether"));
        p.saw("the_nether", 4, 4, true, NOW);
        assertEquals("o 1 2 1700000000\nn 8 9 1700000001\nn 4 4 1760000000\n", text());
    }

    @Test void aFileThatCantBeReadStopsNothing() throws IOException {
        Files.createDirectory(file());
        Portals p = open();
        p.saw("overworld", 1, 1, true, NOW);
        assertEquals(1, all(p, "overworld").size());
        disk.awaitDone();
        assertEquals(2, problems.size());
    }

    // From far away

    @Test void tensOfThousandsAreThinnedOut() {
        PortalFile many = new PortalFile();
        for (int i = 0; i < 40_000; i++) many.all.get("the_nether").put(PortalFile.at(i % 200 * 5, i / 200 * 5), new Seen(1000 + i, 0));
        assertEquals(40_000, many.standing("the_nether"));
        try {
            SafeFile.write(file(), many.text().getBytes());
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        Portals p = open();
        assertEquals(40_000, all(p, "the_nether").size());
        assertEquals(1, p.in("the_nether", 80, 80, 96, 96, 16, 6000).size(), "only the box, and not the one that touches it");
        List<Portal> far = p.in("the_nether", -1e6, -1e6, 1e6, 1e6, 100, 6000);
        assertTrue(far.size() <= 6000 && far.size() > 1000, far.size() + " left");
        assertEquals(1, p.in("the_nether", -1e6, -1e6, 1e6, 1e6, 3e7, 6000).size());
        // The same ones when the view moves a little.
        var moved = new HashSet<>(p.in("the_nether", -1e6 + 500, -1e6, 1e6 + 500, 1e6, 100, 6000));
        assertTrue(moved.containsAll(far));
    }

    // Together with the map

    private static PilotState state(boolean online) { return new PilotState("Tester", online, !online, 0, false, true, false, "minecraft:overworld", 100, 200, 100, 0, 30, 20, 20, 5, 400, 100, 1, "", null); }

    private void look(SavedWorldMap map, int x, Boolean portal) { map.arrived(new SavedWorldMap.Look("overworld", x, 0, new byte[64], Age.NEW, NOW, null, portal)); }

    @Test void theMapPassesThemOnButNotFromTheQueue() {
        Portals p = open();
        SavedWorldMap map = new SavedWorldMap(folder.resolve("map"), 100, () -> state(true), () -> null, List::of);
        map.keepPortals(p);
        look(map, 1, true);
        look(map, 2, true);
        look(map, 2, false);
        look(map, 3, true);
        look(map, 3, null);
        map.lit("overworld", 9, 9, NOW);
        map.close();
        assertEquals(List.of(1, 3, 9), all(p, "overworld").stream().map(Portal::x).sorted().toList());

        SavedWorldMap queue = new SavedWorldMap(folder.resolve("queue"), 100, () -> state(false), () -> null, List::of);
        queue.keepPortals(p);
        look(queue, 1, false);
        look(queue, 20, true);
        queue.close();
        assertEquals(3, all(p, "overworld").size());
    }

    private static ClientboundLevelChunkWithLightPacket sent(int x, int z, int portal) {
        int rack = BlockRegistry.NETHERRACK.minStateId(), at = BlockRegistry.NETHER_PORTAL.minStateId();
        var sections = make(16, false, WASTES, (bx, y, bz) -> y == portal && bx == 1 && bz == 1 ? at : y < 30 ? rack : AIR);
        return new ClientboundLevelChunkWithLightPacket(x, z, sections, new MNBT(new byte[0]), new BlockEntityInfo[0], new LightUpdateData(new long[0], new long[0], new long[0], new long[0], List.of(), List.of()));
    }

    /** With the packets of the server and Zenith's own block names. */
    @Test void packetsInTheNether() {
        Portals p = open();
        SavedWorldMap map = new SavedWorldMap(folder.resolve("map"), 100, () -> state(true), () -> null, List::of);
        map.keepPortals(p);
        PacketHandlerStateCodec<Session> server = new ChunkListener(map, BlockFacts.ofGame(), null).codec().getCodec(ProtocolState.GAME);
        server.handleInbound(new ClientboundRespawnPacket(new PlayerSpawnInfo(DimensionRegistry.THE_NETHER.get().id(), Key.key("minecraft:the_nether"), 5, GameMode.SURVIVAL, GameMode.SURVIVAL, false, false, null, 0, 32), false, false), null);
        int gate = BlockRegistry.NETHER_PORTAL.maxStateId();
        server.handleInbound(sent(2, -3, 100), null);
        server.handleInbound(sent(4, 4, 100), null);
        server.handleInbound(sent(4, 4, -1), null);
        // Lit while the chunk is here, the way the bot does it.
        server.handleInbound(sent(-1, -1, -1), null);
        server.handleInbound(new ClientboundSectionBlocksUpdatePacket(-1, 4, -1, new BlockChangeEntry(-5, 70, -16, gate), new BlockChangeEntry(-5, 71, -16, gate)), null);
        server.handleInbound(new ClientboundBlockUpdatePacket(new BlockChangeEntry(160, 70, 15, gate)), null);
        map.close();
        assertEquals(List.of("-1 -1", "10 0", "2 -3"), all(p, "the_nether").stream().map(one -> one.x() + " " + one.z()).sorted().toList());
        assertEquals(List.of(), all(p, "overworld"));
    }

    // From XaeroPlus

    private Path xaero(String name, String rows) throws Exception {
        Path source = Files.createDirectories(folder.resolve(name));
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + source.resolve(PortalImport.DATABASE)); var s = c.createStatement()) {
            s.execute("PRAGMA journal_mode = WAL");
            s.execute("CREATE TABLE metadata (id INTEGER PRIMARY KEY, version INTEGER)");
            for (String d : new String[]{"overworld", "the_nether"}) s.execute("CREATE TABLE \"minecraft:" + d + "\" (x INTEGER, z INTEGER, foundTime INTEGER, PRIMARY KEY (x, z)) WITHOUT ROWID");
            s.execute("INSERT INTO \"minecraft:the_nether\" VALUES " + rows);
        }
        return source;
    }

    @Test void twoGamesAndTheBotTogether() throws Exception {
        Path made = folder.resolve("made.txt"), account = Files.createDirectories(folder.resolve("account"));
        PortalImport.add(xaero("one", "(1, 1, 1750000000000), (2, -2, 1750000000000), (3, 3, 1750000000000)"), made);
        PortalFile both = PortalImport.add(xaero("two", "(1, 1, 1740000000999), (4, 4, 1750000000000), (5, 5, 1750000000000), (90000000, 0, 1)"), made);
        assertEquals(5, both.standing("the_nether"));
        Files.writeString(account.resolve("portals.txt"), "n 2 -2 1760000000\nn 3 3 1745000000 1755000000\nn 5 5 1700000000 1710000000\nn 7 7 1760000000\no 1 1 1760000000\n");
        MapMerge.portals(made, account);
        PortalFile now = PortalFile.read(account.resolve("portals.txt"));
        var nether = now.all.get("the_nether");
        assertEquals(new Seen(1_740_000_000, 0), nether.get(PortalFile.at(1, 1)), "the first time of both games");
        assertEquals(new Seen(1_750_000_000, 0), nether.get(PortalFile.at(2, -2)));
        assertFalse(nether.get(PortalFile.at(3, 3)).stands(), "the bot saw later that it is gone");
        assertTrue(nether.get(PortalFile.at(5, 5)).stands(), "built again after the bot was there");
        assertTrue(nether.get(PortalFile.at(7, 7)).stands(), "the bot's own");
        assertEquals(5, now.standing("the_nether"));
        assertEquals(1, now.standing("overworld"));
        String once = now.text();
        MapMerge.portals(made, account);
        assertEquals(once, Files.readString(account.resolve("portals.txt")));
        Files.createFile(account.resolve("journal-1.bin"));
        assertThrows(IOException.class, () -> MapMerge.portals(made, account));
    }
}
