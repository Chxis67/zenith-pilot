package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Back from the air into a tunnel in a wall, at the end of which a portal burns. It begins above that, up to three times, as in the trip. */
class GateTest {
    private static final int FLOOR = 100, LONG = 16;
    /** How high the hall is above the end of the tunnel, and how high it comes. */
    private static int roof = 22, HIGH = 15;
    private static final Cell DOOR = new Cell(-1, FLOOR, 0), GATE = new Cell(-LONG, FLOOR, 0);

    /** A hall that begins at x = 0, and a tunnel of two blocks height that comes out in its wall. */
    private static Blocks hall(int out) {
        return new Blocks() {
            @Override public Kind at(int x, int y, int z) {
                boolean hall = x >= 0 && x < 60 && y >= 70 && y < FLOOR + roof && z >= -30 && z < 30;
                if (bent) hall = y >= 92 && y < FLOOR + roof && (x >= 0 && x < 14 && z >= -1 && z < 4 || x >= 7 && x < 14 && z >= -1 && z < 24);
                boolean tunnel = x < 0 && x >= -LONG && z == 0 && (y == FLOOR || y == FLOOR + 1);
                // What stands out below the end of it.
                if (y == FLOOR - 1 && x >= 0 && x < out && z == 0) return Kind.BLOCK;
                return hall || tunnel ? Kind.AIR : Kind.BLOCK;
            }
            @Override public int top(int x, int z) { return 128; }
        };
    }

    /** Low and narrow, and around a corner from the tunnel. As one on the test server. */
    private static boolean bent;

    /** The trip begins it nearer to the door when the hall is low. */
    private static double from(Random r) { return 7 + Math.min(12, HIGH) * 0.5 * (2 * r.nextDouble() - 1); }

    private final java.util.Map<String, Integer> whys = new java.util.TreeMap<>();
    private double slowest;
    private int tries, stood, back;

    private void run(long seed, int out, String trouble) {
        Random r = new Random(seed);
        SkySim w = SkyTries.world(hall(out), seed, SkyTries.TROUBLES.keySet().stream().filter(k -> k.startsWith(trouble)).findFirst().orElseThrow());
        if (bent) {
            boolean north = r.nextBoolean();
            double v = 0.3 + 0.4 * r.nextDouble();
            w.start(9 + 3 * r.nextDouble(), FLOOR + 3 + 4 * r.nextDouble(), north ? 18 + 3 * r.nextDouble() : 6 + 3 * r.nextDouble(), 0, -0.1, north ? -v : v, north ? 180 : 0);
        }
        else w.start(from(r), FLOOR + HIGH + Math.min(4, roof - HIGH - 1.5) * r.nextDouble(), from(r) - 7, 0.8 * r.nextDouble() - 0.4, -0.1, 0.8 * r.nextDouble() - 0.4, 360 * r.nextFloat());
        tries++;
        Cell door = out == 0 ? DOOR : new Cell(out - 1, FLOOR, 0);
        for (int n = 0; n < 3; n++) {
            Perch p = new Perch(10, seed % 2 == 0, door, GATE, r);
            long began = System.nanoTime();
            int t = 0;
            while (t++ < 900 && p.state() != Perch.State.STANDS && p.state() != Perch.State.FAILED && !w.onGround()) {
                var look = p.tick(w, w.gliding());
                w.run(look != null ? look : new Lander.Look(w.yaw() + 90, 0));
            }
            slowest = Math.max(slowest, (System.nanoTime() - began) / 1e6 / t);
            if (w.onGround()) p.tick(w, false);
            if (p.state() == Perch.State.STANDS) break;
            whys.merge(w.onGround() ? "fell to " + (int) w.y() : p.why().replaceAll("-?\\d+", ""), 1, Integer::sum);
            // The wings bring it up again.
            if (w.onGround() || n == 2) return;
            w = SkyTries.world(hall(out), seed + 1000 * (n + 1), SkyTries.TROUBLES.keySet().stream().filter(k -> k.startsWith(trouble)).findFirst().orElseThrow());
            if (bent) w.start(10.5, FLOOR + 6, 19, 0, -0.1, -0.5, 180);
            else w.start(from(r), FLOOR + HIGH, 0, 0, -0.1, 0.3, 0);
        }
        stood++;
        assertEquals("", w.wrong);
        for (int i = 0; i < 20; i++) w.run(Act.still(w));
        var way = Hollow.over(w, Walk.feet(w), GATE, w.has(Stuff.FILLER), true);
        assertNotNull(way, "no way from " + Walk.feet(w));
        Tunnel go = new Tunnel(way, 6);
        for (int i = 0; i < 2000 && go.state() == Tunnel.State.WORKING; i++) w.run(go.tick(w, true));
        if (go.state() == Tunnel.State.DONE && Walk.feet(w).equals(GATE)) back++;
        else System.out.println("seed " + seed + ": " + go.why() + " at " + Walk.feet(w));
        assertEquals(0, w.damage, "seed " + seed);
    }

    @Test void alsoAroundACorner() {
        bent = true;
        roof = 10;
        try {
            for (long seed = 0; seed < 100; seed++) run(seed, 0, seed % 2 == 0 ? "0" : "4");
        } finally { bent = false; }
        String told = "around a corner: " + tries + " tries, " + stood + " stood, " + back + " at the portal, " + Math.round(slowest) + " ms a tick";
        System.out.println(told);
        for (var e : whys.entrySet()) System.out.println(e.getValue() + " x " + e.getKey());
        assertTrue(stood >= tries * 0.8 && back >= stood * 0.97, told);
    }

    @Test void walksBackIntoTheTunnel() {
        boolean bad = false;
        for (int high : new int[]{22, 14, 10}) for (String trouble : new String[]{"0", "4"}) for (int out : new int[]{0, 3}) {
            roof = high;
            HIGH = Math.min(15, high - 5);
            tries = stood = back = 0;
            for (long seed = 0; seed < 50; seed++) run(seed, out, trouble);
            String told = roof + " high, trouble " + trouble + ", " + out + " out: " + tries + " tries, " + stood + " stood, " + back + " at the portal, " + Math.round(slowest) + " ms a tick";
            System.out.println(told);
            bad |= !(stood >= tries * (high > 10 ? 0.95 : 0.7) && back >= stood * 0.97);
        }
        assertFalse(bad);
    }
}
