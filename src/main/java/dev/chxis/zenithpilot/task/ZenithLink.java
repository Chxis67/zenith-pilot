package dev.chxis.zenithpilot.task;

import com.zenith.Proxy;
import com.zenith.cache.data.entity.EntityPlayer;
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

    /** The same ones that the pilot logs out for, at any distance it can see. */
    @Override public boolean strangerNear() {
        return CACHE.getEntityCache().getEntities().values().stream().anyMatch(e -> e instanceof EntityPlayer p && p != CACHE.getPlayerCache().getThePlayer()
            && !PLAYER_LISTS.getFriendsList().contains(p.getUuid()) && !PLAYER_LISTS.getWhitelist().contains(p.getUuid()) && !PLAYER_LISTS.getSpectatorWhitelist().contains(p.getUuid()));
    }

    @Override public boolean chunkLoaded(int chunkX, int chunkZ) { return CACHE.getChunkCache().isChunkLoaded(chunkX, chunkZ); }
}
