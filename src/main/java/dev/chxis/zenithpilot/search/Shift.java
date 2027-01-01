package dev.chxis.zenithpilot.search;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/** Work that comes back now and then, on a thread of its own that rests most of the time. */
final class Shift {
    interface Work { void run() throws IOException; }

    private static final Logger LOG = LoggerFactory.getLogger("ZenithPilot");

    private final String name;
    private final long first, every;
    private final Work work;
    private final Object resting = new Object();
    private volatile boolean stopped;
    private Thread thread;

    /** @param first milliseconds until the first time, and then every so many */
    Shift(String name, long first, long every, Work work) {
        this.name = name;
        this.first = first;
        this.every = every;
        this.work = work;
    }

    synchronized void start() {
        if (thread != null) return;
        thread = new Thread(() -> {
            rest(first);
            while (!stopped) {
                try {
                    work.run();
                } catch (IOException | RuntimeException | OutOfMemoryError e) {
                    LOG.error("{} failed, trying again later", name, e);
                }
                rest(every);
            }
        }, "ZenithPilot " + name);
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /** Never by an interrupt: that can break the reading of a tile, which then looks damaged. */
    void stop() {
        stopped = true;
        synchronized (resting) {
            resting.notifyAll();
        }
    }

    boolean stopped() { return stopped; }

    void rest(long time) {
        long until = System.nanoTime() + time * 1_000_000;
        synchronized (resting) {
            try {
                for (long left; !stopped && (left = until - System.nanoTime()) > 0; ) resting.wait(left / 1_000_000 + 1);
            } catch (InterruptedException e) {
                stopped = true;
            }
        }
    }
}
