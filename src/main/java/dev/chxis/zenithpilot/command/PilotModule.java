package dev.chxis.zenithpilot.command;

import com.github.rfresh2.EventConsumer;
import com.zenith.Proxy;
import com.zenith.event.client.ClientConnectEvent;
import com.zenith.event.client.ClientDisconnectEvent;
import com.zenith.event.client.ClientOnlineEvent;
import com.zenith.event.module.AutoReconnectDecisionEvent;
import com.zenith.module.api.Module;
import com.zenith.network.client.ClientSession;
import com.zenith.network.codec.ClientEventLoopPacketHandler;
import com.zenith.network.codec.PacketHandlerCodec;
import com.zenith.network.codec.PacketHandlerStateCodec;
import dev.chxis.zenithpilot.core.Pilot;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.find.StashFinder;
import dev.chxis.zenithpilot.task.Diary;
import dev.chxis.zenithpilot.task.FlightTasks;
import dev.chxis.zenithpilot.task.News.Tone;
import dev.chxis.zenithpilot.task.Supplies;
import org.geysermc.mcprotocollib.protocol.data.ProtocolState;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundLevelChunkWithLightPacket;

import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import static com.github.rfresh2.EventConsumer.of;
import static com.zenith.Globals.*;

/** Connects tasks, finding and messages to what happens in Zenith. Always on. */
public final class PilotModule extends Module {
    private final Pilot pilot;
    private final FlightTasks tasks;
    private final StashFinder finder;
    private final DiscordNews news;
    private final Diary diary;
    private final Supplies supplies = new Supplies();
    private ScheduledFuture<?> clock;
    /** Where the account was last, for the message when it leaves. */
    private volatile PilotState seen;
    private int seconds;

    public PilotModule(Pilot pilot, FlightTasks tasks, StashFinder finder, DiscordNews news, Diary diary) {
        this.pilot = pilot;
        this.tasks = tasks;
        this.finder = finder;
        this.news = news;
        this.diary = diary;
    }

    @Override public boolean enabledSetting() { return true; }

    @Override public void onEnable() { clock = EXECUTOR.scheduleWithFixedDelay(this::second, 1, 1, TimeUnit.SECONDS); }

    @Override public void onDisable() {
        if (clock != null) clock.cancel(false);
        tasks.save();
        finder.flush();
    }

    @Override public List<EventConsumer<?>> registerEvents() {
        return List.of(
                of(ClientConnectEvent.class, e -> { if (tasks.connected()) CONFIG.client.autoConnect = true; }),
                of(ClientOnlineEvent.class, e -> news.tell(false, Tone.GOOD, "In the world", "Task: " + tasks.describe() + ".", null, Double.NaN, Double.NaN)),
                of(ClientDisconnectEvent.class, this::left),
                of(AutoReconnectDecisionEvent.class, e -> { if (tasks.isLoggedOut()) e.setCancelled(true); }));
    }

    @Override public PacketHandlerCodec registerClientPacketHandlerCodec() {
        return PacketHandlerCodec.clientBuilder()
                .setId("zenith-pilot-finder")
                .setPriority(-20) // after Zenith has the chunk
                .state(ProtocolState.GAME, PacketHandlerStateCodec.clientBuilder()
                        .inbound(ClientboundLevelChunkWithLightPacket.class, (ClientEventLoopPacketHandler<ClientboundLevelChunkWithLightPacket, ClientSession>) this::chunk)
                        .build())
                .build();
    }

    private boolean chunk(ClientboundLevelChunkWithLightPacket p, ClientSession session) {
        var dimension = CACHE.getChunkCache().getCurrentDimension();
        if (dimension == null || Proxy.getInstance().isInQueue()) return true;
        finder.chunk(CONFIG.client.server.address, "minecraft:" + dimension.name(), p.getX(), p.getZ(), dimension.minSection(), p.getSections(), p.getBlockEntities());
        return true;
    }

    private void second() {
        try {
            tasks.tick();
            finder.tick();
            PilotState s = pilot.state();
            if (s == null || !s.online() || s.inQueue()) return;
            seen = s;
            diary.tick(s, System.currentTimeMillis());
            String low = supplies.tick(s);
            if (low != null) news.tell(true, Tone.WARNING, "Running low", low, null, Double.NaN, Double.NaN);
            int minutes = tasks.statusMinutes();
            if (minutes == 0 || ++seconds < minutes * 60) return;
            seconds = 0;
            news.status(s, tasks.describe());
        } catch (Throwable e) {
            // Otherwise the clock would stop.
            error("Something went wrong in the pilot's clock", e);
        }
    }

    private void left(ClientDisconnectEvent e) {
        finder.flush();
        PilotState s = seen;
        seen = null;
        // Trying to connect again and again is not news.
        if (s == null) return;
        diary.left(System.currentTimeMillis());
        boolean asked = tasks.isLoggedOut();
        news.tell(!asked && !e.manualDisconnect(), asked ? Tone.INFO : Tone.WARNING, asked ? "Logged out" : "Left the server",
                e.reason() + "\nLast at " + Look.place(s.dimension(), s.x(), s.y(), s.z()), s.dimension(), s.x(), s.z());
    }
}
