package dev.chxis.zenithpilot;

import com.zenith.plugin.api.Plugin;
import com.zenith.plugin.api.PluginAPI;
import com.zenith.plugin.api.ZenithProxyPlugin;
import dev.chxis.zenithpilot.fly.FlyModule;

@Plugin(
    id = BuildConstants.PLUGIN_ID,
    version = BuildConstants.VERSION,
    description = "Keeps an account flying by itself",
    authors = {"Chxis"},
    mcVersions = {BuildConstants.MC_VERSION}
)
public class ZenithPilotPlugin implements ZenithProxyPlugin {
    @Override
    public void onLoad(PluginAPI api) {
        Config config = api.registerConfig(BuildConstants.PLUGIN_ID, Config.class);
        api.registerModule(new FlyModule(config.fly));
    }
}
