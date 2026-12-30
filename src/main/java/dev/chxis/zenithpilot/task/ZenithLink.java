package dev.chxis.zenithpilot.task;

import com.zenith.Proxy;
import com.zenith.module.impl.AutoReconnect;

import static com.zenith.Globals.*;

public final class ZenithLink implements Link {
    @Override public void logOut() {
        // Otherwise it would come back when Zenith restarts.
        CONFIG.client.autoConnect = false;
        saveConfigAsync();
        MODULE.get(AutoReconnect.class).cancelAutoReconnect();
        if (Proxy.getInstance().isConnected()) Proxy.getInstance().disconnect();
        else Proxy.getInstance().cancelLogin();
    }

    @Override public void logIn() {
        CONFIG.client.autoConnect = true;
        saveConfigAsync();
        if (Proxy.getInstance().isConnected()) return;
        MODULE.get(AutoReconnect.class).cancelAutoReconnect();
        EXECUTOR.execute(Proxy.getInstance()::connectAndCatchExceptions);
    }

    @Override public boolean chunkLoaded(int chunkX, int chunkZ) { return CACHE.getChunkCache().isChunkLoaded(chunkX, chunkZ); }
}
