package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Back from the air into a tunnel in a wall, at the end of which a portal burns. It begins above that, up to three times, as in the trip. */
class GateTest {
    private static final int FLOOR = 100, LONG = 16, HIGH = 15;
    private static final Cell DOOR = new Cell(-1, FLOOR, 0), GATE = new Cell(-LONG, FLOOR, 0);

    /** A hall that begins at x = 0, and a tunnel of two blocks height that comes out in its wall. */
    private static Blocks hall(int out) {
        return new Blocks() {
            @Override public Kind at(int x, int y, int z) {
                boolean hall = x >= 0 && x < 60 && y >= 70 && y < 122 && z >= -30 && z < 30;
                boolean tunnel = x < 0 && x >= -LONG && z == 0 && (y == FLOOR || y == FLOOR + 1);
                // What stands out below the end of it.
                if (y == FLOOR - 1 && x >= 0 && x < out && z == 0) return Kind.BLOCK;
                return hall || tunnel ? Kind.AIR : Kind.BLOCK;
            }
            @Override public int top(int x, int z) { return 128; }
        };
    }

    private int tries, stood, back;

    private void run(long seed, int out, String trouble) {
        Random r = new Random(seed);
        SkySim w = SkyTries.world(hall(out), seed, SkyTries.TROUBLES.keySet().stream().filter(k -> k.startsWith(trouble)).findFirst().orElseThrow());
        w.start(3 + 18 * r.nextDouble(), FLOOR + HIGH + 4 * r.nextDouble(), -9 + 18 * r.nextDouble(), 0.8 * r.nextDouble() - 0.4, -0.1, 0.8 * r.nextDouble() - 0.4, 360 * r.nextFloat());
        tries++;
        Cell door = out == 0 ? DOOR : new Cell(out - 1, FLOOR, 0);
        for (int n = 0; n < 3; n++) {
            Perch p = new Perch(10, seed % 2 == 0, door, r);
            int t = 0;
            while (t++ < 900 && p.state() != Perch.State.STANDS && p.state() != Perch.State.FAILED && !w.onGround()) {
                var look = p.tick(w, w.gliding());
                w.run(look != null ? look : new Lander.Look(w.yaw() + 90, 0));
            }
            if (w.onGround()) p.tick(w, false);
            if (p.state() == Perch.State.STANDS) break;
            // The wings bring it up again.
            if (w.onGround() || n == 2) return;
            w = SkyTries.world(hall(out), seed + 1000 * (n + 1), SkyTries.TROUBLES.keySet().stream().filter(k -> k.startsWith(trouble)).findFirst().orElseThrow());
            w.start(3 + 18 * r.nextDouble(), FLOOR + HIGH, 0, 0, -0.1, 0.3, 0);
        }
        stood++;
        assertEquals("", w.wrong);
        for (int i = 0; i < 20; i++) w.run(Act.still(w));
        var way = Hollow.over(w, Walk.feet(w), GATE);
        assertNotNull(way, "no way from " + Walk.feet(w));
        Tunnel go = new Tunnel(way, 6);
        for (int i = 0; i < 2000 && go.state() == Tunnel.State.WORKING; i++) w.run(go.tick(w, true));
        if (go.state() == Tunnel.State.DONE && Walk.feet(w).equals(GATE)) back++;
        else System.out.println("seed " + seed + ": " + go.why() + " at " + Walk.feet(w));
        assertEquals(0, w.damage, "seed " + seed);
    }

    @Test void walksBackIntoTheTunnel() {
        for (String trouble : new String[]{"0", "4"}) for (int out : new int[]{0, 3}) {
            tries = stood = back = 0;
            for (long seed = 0; seed < 150; seed++) run(seed, out, trouble);
            String told = "trouble " + trouble + ", " + out + " out: " + tries + " tries, " + stood + " stood, " + back + " at the portal";
            System.out.println(told);
            assertTrue(stood >= tries * 0.85 && back >= stood * 0.97, told);
        }
    }
}
