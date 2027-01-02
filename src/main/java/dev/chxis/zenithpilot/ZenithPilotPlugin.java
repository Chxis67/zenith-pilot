package dev.chxis.zenithpilot;

import com.zenith.feature.queue.Queue;
import com.zenith.network.codec.PacketCodecRegistries;
import com.zenith.plugin.api.Plugin;
import com.zenith.plugin.api.PluginAPI;
import com.zenith.plugin.api.ZenithProxyPlugin;
import dev.chxis.zenithpilot.command.PilotParts;
import dev.chxis.zenithpilot.fly.FlyModule;
import dev.chxis.zenithpilot.nether.LandMemory;
import dev.chxis.zenithpilot.search.GapTrails;
import dev.chxis.zenithpilot.search.Suggestions;
import dev.chxis.zenithpilot.web.MapLinkDoor;
import dev.chxis.zenithpilot.web.WebSettings;
import dev.chxis.zenithpilot.web.WebSite;
import dev.chxis.zenithpilot.world.BlockFacts;
import dev.chxis.zenithpilot.world.ChunkListener;
import dev.chxis.zenithpilot.world.SavedWorldMap;
import dev.chxis.zenithpilot.xaero.SurfaceLog;
import dev.chxis.zenithpilot.xaero.XaeroBlocks;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static com.zenith.Globals.CONFIG;
import static com.zenith.Globals.saveConfigAsync;

@Plugin(
    id = BuildConstants.PLUGIN_ID,
    version = BuildConstants.VERSION,
    description = "Keeps an account flying by itself",
    authors = {"Chxis"},
    mcVersions = {BuildConstants.MC_VERSION}
)
public class ZenithPilotPlugin implements ZenithProxyPlugin {
    /** Every account has a Zenith folder of its own, and this is inside it. */
    private static final Path FOLDER = Path.of("plugins", "config", BuildConstants.PLUGIN_ID);
    private static final int MAP_MEGABYTES = 10_000, XAERO_MEGABYTES = 4000, PLAN = 400;

    private volatile PilotParts parts;
    private WebSite site;

    @Override
    public void onLoad(PluginAPI api) {
        var log = api.getLogger();
        var config = api.registerConfig(BuildConstants.PLUGIN_ID, Config.class);
        var pilot = new FlyModule(config.fly, FOLDER.resolve("move-backs"));
        api.registerModule(pilot);
        api.registerModule(pilot.ground());

        var map = new SavedWorldMap(FOLDER, MAP_MEGABYTES, pilot::state,
            () -> parts == null ? null : parts.tasks().plan(PLAN), () -> parts == null ? List.of() : parts.finds().all());
        pilot.map(map);
        var netherLand = new LandMemory(FOLDER.resolve("nether-land"), config.fly.netherMemoryMegabytes, () -> config.fly.netherMemory ? config.fly.netherMemoryDays : 0);
        pilot.remember(netherLand);
        netherLand.start();
        var suggestions = new Suggestions(FOLDER, map.squares());
        var gapTrails = new GapTrails(map.squares());
        try {
            parts = new PilotParts(FOLDER, pilot, map, suggestions, log);
        } catch (IOException e) {
            log.error("The saved task can't be read, so there are no tasks, no pilot command and no website. It only flies straight on", e);
        }
        XaeroBlocks xaero = null;
        SurfaceLog surfaces = null;
        try {
            xaero = XaeroBlocks.ofGame();
            surfaces = new SurfaceLog(FOLDER.resolve("xaero"), XAERO_MEGABYTES, xaero);
            surfaces.start();
            map.keepSurfaces(surfaces);
        } catch (IOException | RuntimeException e) {
            log.error("Nothing is kept for the Xaero map, everything else goes on", e);
            xaero = null;
        }
        if (parts != null) map.keepPortals(parts.portals());
        map.start();
        PacketCodecRegistries.CLIENT_REGISTRY.register(new ChunkListener(map, BlockFacts.ofGame(), xaero).codec());
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            suggestions.stop();
            gapTrails.stop();
            if (site != null) site.stop();
            map.close();
            netherLand.close();
            if (parts != null) parts.portals().finish();
        }, "Zenith Pilot map shutdown"));
        if (parts == null) return;

        parts.tasks().shortestTrip(() -> config.fly.netherFrom);
        parts.finds(config.finds, () -> saveConfigAsync());
        pilot.onDanger(parts.tasks()::logOut);
        pilot.onStranger(parts.tasks()::logOutFor);
        pilot.ground().onObsidian(parts.tasks()::goThroughNether);
        api.registerModule(parts.module());
        api.registerCommand(parts.command());
        parts.begin();
        suggestions.start();
        // Zenith connects after an update even with autoConnect off.
        if (parts.tasks().isLoggedOut()) CONFIG.autoUpdater.shouldReconnectAfterAutoUpdate = false;
        try {
            site = new WebSite(WebSettings.load(FOLDER), pilot, parts.tasks(), parts.finds(), map, Queue::getQueueWait);
            site.suggest(suggestions);
            site.foresee(gapTrails);
            site.show(parts.portals());
            site.show(netherLand);
            gapTrails.start();
            site.count(parts.diary());
            if (surfaces != null) openForMapLink(surfaces, log);
            site.start();
        } catch (Exception e) {
            log.error("The website didn't start, so it flies on without", e);
        }
    }

    private void openForMapLink(SurfaceLog surfaces, ComponentLogger log) {
        try {
            site.open(new MapLinkDoor(FOLDER, surfaces));
        } catch (IOException e) {
            log.error("Map Link can't fetch chunks for the Xaero map", e);
        }
    }
}
