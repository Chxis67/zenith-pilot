package dev.chxis.zenithpilot;

import com.zenith.plugin.api.Plugin;
import com.zenith.plugin.api.PluginAPI;
import com.zenith.plugin.api.ZenithProxyPlugin;
import dev.chxis.zenithpilot.command.PilotParts;
import dev.chxis.zenithpilot.core.WorldMap;
import dev.chxis.zenithpilot.fly.FlyModule;

import java.io.IOException;
import java.nio.file.Path;

import static com.zenith.Globals.CONFIG;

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

    @Override
    public void onLoad(PluginAPI api) {
        var config = api.registerConfig(BuildConstants.PLUGIN_ID, Config.class);
        var pilot = new FlyModule(config.fly);
        api.registerModule(pilot);
        try {
            var parts = new PilotParts(FOLDER, pilot, new NoMap(), api.getLogger());
            pilot.onDanger(parts.tasks()::logOut);
            api.registerModule(parts.module());
            api.registerCommand(parts.command());
            parts.begin();
            // Zenith connects after an update even with autoConnect off.
            if (parts.tasks().isLoggedOut()) CONFIG.autoUpdater.shouldReconnectAfterAutoUpdate = false;
        } catch (IOException e) {
            api.getLogger().error("The saved task can't be read, so there are no tasks and no pilot command. It only flies straight on", e);
        }
    }

    /** Until the map part is here. */
    private static final class NoMap implements WorldMap {
        @Override public Age age(String dimension, int chunkX, int chunkZ) { return Age.UNKNOWN; }
        @Override public byte[] picture(String dimension, int centerX, int centerZ, int blocksAcross, int pixels) { return null; }
    }
}
