package dev.chxis.zenithpilot.ground;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Many tries of the same kind, and what came out of them. */
final class SkyTries {
    /** Each stays for a bit more than a minute, so there is about one within 128 blocks at any time. */
    static final double GHASTS = 1 / 1600.0;

    static final Map<String, Consumer<SkySim>> TROUBLES = new TreeMap<>(Map.ofEntries(
        kind("0 only lag", w -> { }),
        kind("1 the first ones refused", w -> w.firstRefused = w.random.nextInt(1, 7)),
        kind("2 a third of all in the air refused", w -> w.refuseAir = 0.33),
        kind("3 one in the air every two seconds", w -> w.gap = 40),
        kind("4 every tenth block refused", w -> w.refuse = w.refuseAir = 0.1),
        kind("5 glide ended, moved back, silent", w -> {
            w.endsGlide = 0.004;
            w.movesBack = 0.002;
            w.silent = 0.001;
        }),
        kind("6 pushed off now and then", w -> w.pushes = 0.004),
        kind("7 cut off now and then", w -> { }),
        kind("8 the elytra stops for good", w -> { }),
        kind("9 none in the air at all", w -> w.refuseAir = 1),
        kind("a no answer to half of those in the air", w -> w.drops = 0.5),
        kind("b a line of 400 to 1200 ms", w -> {
            w.msUp = w.random.nextInt(200, 601);
            w.msDown = w.random.nextInt(200, 601);
        }),
        kind("d a line that loses clicks", w -> w.drops = w.dropsOthers = 0.03),
        kind("g ghasts", w -> w.ghasts = GHASTS),
        kind("h ghasts, and netherrack for the platform", w -> {
            w.ghasts = GHASTS;
            w.bag.put(Stuff.FILLER, 64);
        }),
        kind("j refuses after five clicks at what nobody sees", w -> w.unseenMost = 5),
        kind("i five times as many ghasts", w -> w.ghasts = 5 * GHASTS),
        kind("c everything at once, but less of it", w -> {
            w.refuse = w.refuseAir = w.drops = 0.05;
            w.endsGlide = 0.001;
            w.movesBack = w.silent = w.pushes = 0.0005;
        })));

    private static Map.Entry<String, Consumer<SkySim>> kind(String name, Consumer<SkySim> how) { return Map.entry(name, how); }

    int wentOut, flownOn, outs, came, shots, hits, broken;
    double leastHealth = 20;
    int slowed, tries, done, falls, places, clicks, taken, refused, deaths, hurt, nothing, ownWay, wrong, bumps, cuts, unseen, unlooked;
    long ticks, down, bottom, rest;
    double worstDamage, obsidian, lowest = Double.POSITIVE_INFINITY, lostMost;
    final List<Integer> times = new ArrayList<>(), used = new ArrayList<>();
    final List<Double> lost = new ArrayList<>();
    final Map<String, Integer> why = new TreeMap<>();
    String firstWrong = "";

    /** Like the flight in the overworld: anywhere in its swings. */
    static void cruise(SkySim w) {
        Random r = w.random;
        double a = r.nextDouble(6.283), s = r.nextDouble(0.5, 2.6);
        w.start(r.nextDouble(-300, 300), r.nextDouble(450, 570), r.nextDouble(-300, 300), s * Math.cos(a), r.nextDouble(-1.6, 1), s * Math.sin(a), r.nextFloat(-60, 40));
    }

    static SkySim world(Blocks base, long seed, String trouble) {
        SkySim w = new SkySim(base, new Random(seed));
        w.msUp = w.random.nextInt(126);
        w.msDown = w.random.nextInt(126);
        w.jitter = w.random.nextInt(30);
        w.later = 1;
        TROUBLES.get(trouble).accept(w);
        return w;
    }

    void add(SkyRun run, String trouble, int longest) {
        SkySim w = run.w;
        if (trouble.startsWith("7")) run.cut = 0.003;
        if (trouble.startsWith("c")) run.cut = 0.0005;
        while (w.tick < longest && run.tick()) if (trouble.startsWith("8") && !w.broken && w.y() < 295 && w.random.nextInt(40) == 0) w.breaks();
        tries++;
        slowed += run.slowed;
        flownOn += run.flownOn;
        outs += run.outs;
        wentOut += run.wentOut;
        came += w.ghastsCame;
        shots += w.shots;
        hits += w.hits;
        broken += w.broken2;
        leastHealth = Math.min(leastHealth, w.lowestHealth);
        falls += run.falls;
        places += run.places;
        clicks += w.airClicks;
        taken += w.airTaken;
        refused += w.airRefused;
        nothing += w.stoodOnNothing;
        ownWay += w.ownWay;
        unseen += w.unseen;
        unlooked += w.unlooked;
        wrong += w.wrongClicks;
        bumps += w.bumps;
        cuts += w.cuts;
        if (firstWrong.isEmpty()) firstWrong = w.wrong;
        if (w.damage > 0) hurt++;
        worstDamage = Math.max(worstDamage, w.worstDamage);
        if (w.damage >= 20 || w.lava) deaths++;
        lowest = Math.min(lowest, run.lowest);
        lost.addAll(run.lost);
        if (run.done()) {
            done++;
            times.add(w.tick);
            used.add(64 - w.bag.get(Stuff.OBSIDIAN));
            down += run.downTicks;
            bottom += run.baseTicks;
            rest += run.frameTicks;
        } else why.merge(w.damage >= 20 ? "died of a fall" : w.lava ? "died in lava" : run.why.isEmpty() ? "still at it" : run.why, 1, Integer::sum);
    }

    private static <T extends Comparable<T>> T at(List<T> all, double part) {
        if (all.isEmpty()) return null;
        List<T> sorted = new ArrayList<>(all);
        Collections.sort(sorted);
        return sorted.get((int) Math.min(sorted.size() - 1, sorted.size() * part));
    }

    @Override public String toString() {
        int n = Math.max(1, done);
        return String.format(java.util.Locale.ROOT, "%d of %d done; %d fell off, %d hurt (%.0f at most), %d dead; in the air %d clicks, %d taken, %d places in vain; height for a refused click %.1f, 99%% %.1f; %.0f s (down %.0f, platform %.0f, portal %.0f), 99%% %.0f s; obsidian %s, 99%% %s, most %s; on nothing %d, own way %d, misclicks %d %s, at what nobody sees %d, without looking %d, bumps %d, cuts %d; slowly %d; lowest %.0f; %s%s",
            done, tries, falls, hurt, worstDamage, deaths, clicks, taken, places, lost.isEmpty() ? 0.0 : at(lost, 0.5), lost.isEmpty() ? 0.0 : at(lost, 0.99), (down + bottom + rest) / 20.0 / n, down / 20.0 / n, bottom / 20.0 / n, rest / 20.0 / n,
            times.isEmpty() ? 0.0 : at(times, 0.99) / 20.0, at(used, 0.5), at(used, 0.99), at(used, 1), nothing, ownWay, wrong, firstWrong, unseen, unlooked, bumps, cuts, slowed, lowest, why, came == 0 ? "" : String.format(java.util.Locale.ROOT, "; %d ghasts, %d shots, %d hits, %d blocks broken, flew on %d times, logged out %d times, the portal went out %d times, least health %.0f", came, shots, hits, broken, flownOn, outs, wentOut, leastHealth));
    }

    public static void main(String[] a) {
        int runs = Integer.parseInt(a[0]);
        for (String t : TROUBLES.keySet()) {
            if (a.length > 1 && !t.startsWith(a[1])) continue;
            SkyTries all = new SkyTries();
            for (int i = 0; i < runs; i++) {
                SkySim w = world(new Hills(i % 7), i * 31L + t.charAt(0), t);
                cruise(w);
                all.add(new SkyRun(w, false, 10, null), t, 24_000);
            }
            System.out.println(t + ": " + all);
        }
    }
}
