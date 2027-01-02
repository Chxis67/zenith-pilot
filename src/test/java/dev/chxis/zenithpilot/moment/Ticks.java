package dev.chxis.zenithpilot.moment;

import java.util.List;

/** Made-up ticks: a glide to the east, unless a test wants something else. */
final class Ticks {
    long time = 1_800_000_000_000L;
    double x = 51_234.25, y = 150, z = -76_543.75;
    String world = "overworld", doing = "Gliding down", by = "";
    boolean gliding = true, stands, lands;
    int waits, hurts;
    float health = 20, extra;
    List<Tick.Near> monsters = List.of();
    Tick.Cube around;

    Tick next() {
        time += 50;
        x += 1.5;
        return new Tick(time, world, x, y, z, 1.5, -0.1, 0, -90, 12, 3.5f, stands, gliding, false, lands, waits, 7, 2, true, health, extra, 18, hurts, by, 400, List.of(1, 2, 3, 4, 5, 6), 64, 2, 3, null, doing, 19.96, monsters, around);
    }

    /** @return the last moment that was over in that time, or null */
    Tape.Stretch run(Tape tape, int ticks) {
        Tape.Stretch last = null;
        for (int i = 0; i < ticks; i++) {
            var s = tape.tick(next());
            if (s != null) last = s;
        }
        return last;
    }
}
