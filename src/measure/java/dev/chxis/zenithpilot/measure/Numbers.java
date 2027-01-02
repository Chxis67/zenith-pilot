package dev.chxis.zenithpilot.measure;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** What was measured of one version, as it is written to the file. */
public final class Numbers {
    /** One thing that was measured, with a number for each seed. NaN where there is nothing to say, like the way of a trip that never arrived. */
    public static final class Row {
        public String what, unit;
        public boolean moreIsBetter;
        public double[] bySeed;
    }

    /** Flies one made-up world. The same seed is the same world for every version. Returns a number for each name. */
    public interface World { double[] fly(long seed); }

    public static final String SHARE = "%";

    public String version;
    public boolean quick;
    /** What this version couldn't be measured in. */
    public final List<String> cant = new ArrayList<>();
    public final List<Row> rows = new ArrayList<>();
    /** The first error of each kind of world, for a person to look at. */
    public final List<String> errors = new ArrayList<>();
    private final transient int threads;

    Numbers(String version, boolean quick, int threads) {
        this.version = version;
        this.quick = quick;
        this.threads = threads;
    }

    /**
     * Flies seeds 1 to so many, and notes the numbers under the names.
     * @param names what, unit, and "+" when more is better or "-"
     */
    public void measure(String kind, int seeds, String[][] names, World world) {
        double[][] all = new double[names.length + 1][seeds];
        long began = System.nanoTime();
        // A flight that never ends must not keep the program alive.
        var pool = Executors.newFixedThreadPool(threads, Thread.ofPlatform().daemon().factory());
        for (int i = 0; i < seeds; i++) {
            int at = i;
            pool.submit(() -> {
                double[] got = new double[names.length];
                Arrays.fill(got, Double.NaN);
                try {
                    got = world.fly(at + 1);
                } catch (Throwable e) {
                    all[names.length][at] = 100;
                    synchronized (errors) { if (errors.stream().noneMatch(s -> s.startsWith(kind))) errors.add(kind + ", seed " + (at + 1) + ": " + e + " at " + e.getStackTrace()[0]); }
                }
                for (int n = 0; n < names.length; n++) all[n][at] = got[n];
            });
        }
        pool.shutdown();
        try {
            if (!pool.awaitTermination(20, TimeUnit.MINUTES)) throw new IllegalStateException(kind + " never ended");
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        System.out.printf(Locale.ROOT, "   %s: %d flights in %.0f s%n", kind, seeds, (System.nanoTime() - began) / 1e9);
        for (int n = 0; n < names.length; n++) add(names[n][0], names[n][1], names[n][2].equals("+"), all[n]);
        add(kind + ": flights that broke with an error", SHARE, false, all[names.length]);
    }

    private void add(String what, String unit, boolean moreIsBetter, double[] bySeed) {
        Row r = new Row();
        r.what = what;
        r.unit = unit;
        r.moreIsBetter = moreIsBetter;
        r.bySeed = bySeed;
        rows.add(r);
    }
}
