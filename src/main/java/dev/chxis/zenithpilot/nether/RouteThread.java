package dev.chxis.zenithpilot.nether;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/** One thread of its own with low priority. */
final class RouteThread implements Router {
    private static final Logger LOG = LoggerFactory.getLogger("ZenithPilot");
    private static final RouteSearch.Route NONE = new RouteSearch.Route(new double[0][], false, true, null, false, 0, 0);

    private final ExecutorService thread = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "zenith-pilot-nether-route");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private final RouteSearch search = new RouteSearch();
    private final AtomicReference<RouteSearch.Route> found = new AtomicReference<>();
    /** Only the bot's thread looks at this one. */
    private boolean busy;

    @Override public void ask(RouteSearch.Want want) {
        if (busy) return;
        busy = true;
        thread.execute(() -> {
            try {
                found.set(search.find(want));
            } catch (Throwable e) {
                LOG.error("Looking for a way through the nether failed", e);
                found.set(NONE);
            }
        });
    }

    @Override public RouteSearch.Route take() {
        var route = found.getAndSet(null);
        if (route != null) busy = false;
        return route;
    }

    @Override public boolean busy() { return busy; }
    @Override public void close() { thread.shutdownNow(); }
}
