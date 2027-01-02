package dev.chxis.zenithpilot.fly;

import com.zenith.event.client.ClientDisconnectEvent;
import com.zenith.event.module.TotemPopEvent;
import dev.chxis.zenithpilot.core.Moment;
import dev.chxis.zenithpilot.core.Moment.Kind;
import dev.chxis.zenithpilot.moment.Recording;
import org.geysermc.mcprotocollib.protocol.data.game.PlayerListEntry;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static com.zenith.Globals.CACHE;
import static org.junit.jupiter.api.Assertions.*;

/** The recordings of bad moments, with the real flying module. */
class WitnessTest {
    @TempDir Path folder;
    private FakeClient c;

    @BeforeEach void begin() {
        c = new FakeClient(folder);
        c.pack();
    }

    @AfterEach void end() {
        CACHE.getTabListCache().getTablist().clear();
        c.end();
    }

    private void disconnect(String reason) { c.event(new ClientDisconnectEvent(reason)); }

    private Moment one() {
        assertEquals(1, c.recorded().size(), () -> c.recorded().toString());
        return c.recorded().getFirst();
    }

    private Recording file() throws IOException { return Recording.read(folder.resolve("bad-moments").resolve(one().file())); }

    @Test void aKickIsRecordedWithWhatWasThere() throws IOException {
        c.monster(EntityType.GHAST, 20.5, 70, 8.5);
        c.tick(100);
        disconnect("Flying is not enabled on this server");
        assertEquals(Kind.DISCONNECTED, one().kind());
        assertEquals("Lost the connection: Flying is not enabled on this server", one().text());
        var ticks = file().ticks();
        assertEquals(100, ticks.size());
        var last = ticks.getLast();
        assertEquals(FakeClient.FLOOR, last.y());
        assertEquals(20, last.health());
        assertEquals(20, last.food());
        assertEquals(64 * 7, last.rockets());
        assertTrue(last.stands() && last.known() && !last.gliding());
        assertEquals("ghast", last.monsters().getFirst().kind());
        assertEquals(-90, last.monsters().getFirst().yaw(), 0.1);
        assertEquals(CACHE.getPlayerCache().getInventoryCache().getPlayerInventory().getItemStack(6).getId(), last.wears().get(1));
        assertEquals(10, ticks.stream().filter(t -> t.around() != null).count());
        var cube = ticks.getFirst().around();
        assertEquals(1, cube.states()[0], "stone below");
        assertEquals(0, cube.states()[cube.states().length - 1], "air above");
    }

    /** Zenith stops its bot because of the same news, at the usual priority, and that must not come first. */
    @Test void hearsOfALostConnectionBeforeTheBotStops() {
        assertTrue(c.fly.registerEvents().stream().filter(e -> e.eventClass() == ClientDisconnectEvent.class).anyMatch(e -> e.priority() > 1000));
        c.tick(60);
        disconnect(null);
        c.call("handOver");
        assertEquals("Lost the connection", one().text());
    }

    @Test void nothingIsKeptOfTheQueue() {
        c.tick(60);
        c.queue(true);
        c.tick(60);
        disconnect("Timed out");
        assertEquals(List.of(), c.recorded());
    }

    @Test void whatSomeoneAskedForIsNoBadMoment() {
        for (String reason : List.of("Manual Disconnect", "System Disconnect", "Server closed.", "Proxy shutting down")) {
            c.tick(20);
            disconnect(reason);
        }
        assertEquals(List.of(), c.recorded());
    }

    @Test void aLogOutBecauseOfDangerIsOneMomentWithItsReason() throws IOException {
        c.tick(60);
        c.fly.out("there is a wither", 5);
        c.tick(2);
        disconnect("Manual Disconnect");
        assertEquals(Kind.LOGGED_OUT, one().kind());
        assertEquals("Logged out: there is a wither", one().text());
        assertEquals(62, file().ticks().size());
    }

    @Test void nobodyIsNamed() throws IOException {
        var who = new UUID(3, 3);
        var entry = new PlayerListEntry(who);
        entry.setProfile(new org.geysermc.mcprotocollib.auth.GameProfile(who, "Stranger7"));
        CACHE.getTabListCache().add(entry);
        var other = new com.zenith.cache.data.entity.EntityPlayer();
        other.setUuid(who).setEntityId(99).setEntityType(EntityType.PLAYER).setX(18.5).setY(64).setZ(8.5);
        CACHE.getEntityCache().add(other);
        c.tick(60);
        assertTrue(c.fly.strangerOut(64));
        assertTrue(c.warning().contains("Stranger7"), "the owner still gets the name");
        disconnect("Manual Disconnect");
        assertEquals("Logged out: a player was 10 blocks away", one().text());
        assertEquals("a player", file().ticks().getLast().monsters().getFirst().kind());
        try (var in = new java.util.zip.GZIPInputStream(Files.newInputStream(folder.resolve("bad-moments").resolve(one().file())))) {
            assertFalse(new String(in.readAllBytes()).contains("Stranger7"));
        }
    }

    @Test void aTotemThatGoesOff() {
        c.tick(60);
        c.event(new TotemPopEvent(CACHE.getPlayerCache().getEntityId() + 1));
        c.tick(150);
        assertEquals(List.of(), c.recorded());
        c.config.logOutOnTotem = false;
        c.event(new TotemPopEvent(CACHE.getPlayerCache().getEntityId()));
        c.tick(150);
        assertEquals(Kind.TOTEM, one().kind());
    }

    @Test void healthThatIsLost() {
        c.config.logOutHealth = 0;
        c.tick(60);
        c.hit(-1, 7);
        c.tick(150);
        assertEquals("Lost 7 health", one().text());
    }

    @Test void nothingWithTheSettingOff() {
        c.fly.recordMoments(false);
        assertFalse(c.fly.recordsMoments());
        c.tick(60);
        disconnect("Timed out");
        assertEquals(List.of(), c.recorded());
        assertFalse(Files.exists(folder.resolve("bad-moments")));
    }

    @Test void whatIsWrongInTheRecorderNeverGetsToTheFlight() {
        c.tick(30);
        FakeClient.set(c.fly.witness(), "tape", null);
        c.tick(30);
        c.fly.out("there is a wither", 5);
        disconnect("Timed out");
        assertEquals(List.of(5), c.outs);
        assertEquals(List.of(), c.recorded());
    }

    /** Out of a glide onto a block in the air, and a portal on it. */
    @Test void aLandingThatWorksIsNoBadMoment() throws IOException {
        end();
        var s = new SkyClient(folder);
        c = s.c;
        s.world(false, 300, 1, 50);
        c.fly.beginTrip(40_000, 0);
        c.settle();
        for (int i = 0; i < 20 * 60 && !s.inPortal(); i++) s.step();
        assertTrue(s.inPortal(), c::doing);
        assertEquals(List.of(), c.recorded());
        disconnect("Timed out");
        var ticks = file().ticks();
        assertTrue(ticks.size() > 100);
        assertEquals("to the first portal", ticks.getLast().leg());
        assertTrue(ticks.getLast().doing().contains("portal"), ticks.getLast().doing());
        System.out.printf("A recording of %d ticks with a landing and a portal has %d bytes%n", ticks.size(), Files.size(folder.resolve("bad-moments").resolve(one().file())));
    }

    @Test void onlyTheReasonOfALogOutIsKept() {
        c.tick(60);
        c.fly.out("it was running low. Join the account and put more in its bag", 0);
        disconnect("Manual Disconnect");
        assertEquals("Logged out: it was running low", one().text());
    }

    /** Only tells how long it takes. */
    @Test void costsLittle() throws IOException {
        for (int i = 0; i < 40; i++) c.monster(EntityType.HOGLIN, 100 + i, 8.5 + i, 64, 20.5, false);
        for (int i = 0; i < 400; i++) {
            var e = new PlayerListEntry(new UUID(5, i));
            e.setProfile(new org.geysermc.mcprotocollib.auth.GameProfile(new UUID(5, i), "Player_" + i));
            CACHE.getTabListCache().add(e);
        }
        c.tick(5);
        var steady = (Steady) FakeClient.get(c.fly, "steady");
        var s = c.fly.state();
        var took = new long[10_000];
        var r = new java.util.Random(1);
        for (int i = -20_000; i < took.length; i++) {
            // Nothing stays the same from one tick to the next, which is the worst for the size.
            CACHE.getPlayerCache().setYaw(360 * r.nextFloat()).setPitch(90 * r.nextFloat());
            c.at(8.5 + 30 * r.nextDouble(), 66 + 20 * r.nextDouble(), 8.5 + 30 * r.nextDouble());
            com.zenith.Globals.BOT.getVelocity().set(r.nextDouble(), -r.nextDouble(), r.nextDouble());
            long from = System.nanoTime();
            c.fly.witness().tick(s, "Gliding down", null, 1f, false, 0, steady, 0, true);
            if (i >= 0) took[i] = System.nanoTime() - from;
        }
        c.fly.witness().happened(Kind.FAILED, "It didn't land");
        c.fly.witness().stop();
        java.util.Arrays.sort(took);
        System.out.printf("A tick takes %.1f us on average, %.1f at most in 99 of 100, the longest %.0f. A recording of %d ticks has %d bytes%n", java.util.Arrays.stream(took).average().orElseThrow() / 1000, took[took.length * 99 / 100] / 1000.0,
            took[took.length - 1] / 1000.0, file().ticks().size(), Files.size(folder.resolve("bad-moments").resolve(one().file())));
        assertTrue(took[took.length / 2] < 1_000_000, "half of them take less than a millisecond");
    }
}
