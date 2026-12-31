package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** A block under itself where it is too tight to fly, and the way out from there. */
class PerchTest {
    private static final int FLOOR = 105, ROOF = 120;

    /** A slot under the roof, and behind some rock beside it a hall. */
    private static Blocks slot(int wide, int rock) {
        return new Blocks() {
            @Override public Kind at(int x, int y, int z) {
                boolean slot = x >= 0 && x < wide && y >= FLOOR && y < ROOF && z >= -13 && z < 13;
                boolean hall = x >= wide + rock && x < wide + rock + 90 && y >= 60 && y < ROOF && z >= -60 && z < 60;
                return slot || hall ? Kind.AIR : Kind.BLOCK;
            }
            @Override public int top(int x, int z) { return 128; }
        };
    }

    private static final Hollow.Facts PLAIN = new Hollow.Facts() {
        @Override public boolean built(Cell c) { return false; }
        @Override public boolean slow(Cell c) { return false; }
    };

    private int stands, digs, tries, worst;
    private double damage;

    private void run(long seed, int wide, double y, String trouble) {
        Random r = new Random(seed);
        SkySim w = SkyTries.world(slot(wide, 9), seed, SkyTries.TROUBLES.keySet().stream().filter(k -> k.startsWith(trouble)).findFirst().orElseThrow());
        double speed = 0.1 + 0.6 * r.nextDouble();
        w.start(wide / 2.0 + 0.4 * (r.nextDouble() - 0.5), y, -6 + 6 * r.nextDouble(), 0, -0.1, speed, 0);
        Perch p = new Perch(10, seed % 2 == 0, r);
        int t = 0;
        while (t++ < 600 && p.state() != Perch.State.STANDS && p.state() != Perch.State.FAILED && !w.onGround()) {
            var look = p.tick(w, w.gliding());
            // Whoever flies there otherwise turns on the spot, too.
            w.run(look != null ? look : new Lander.Look(w.yaw() + 90, 0));
        }
        if (w.onGround()) p.tick(w, false);
        tries++;
        damage = Math.max(damage, w.damage);
        if (p.state() != Perch.State.STANDS) return;
        stands++;
        worst = Math.max(worst, t);
        assertEquals("", w.wrong);
        assertTrue(p.block().y() + 1 - FLOOR >= 4, "a monster reaches it: " + p.block());
        for (int i = 0; i < 40; i++) w.run(Act.still(w));
        assertTrue(w.onGround() && w.y() > FLOOR + 3, "it stays there");
        var view = Hollow.look(w, PLAIN, Walk.feet(w), 64, true, true);
        assertEquals(Hollow.Do.DIG, view.next(true), view.toString());
        Tunnel dig = new Tunnel(view.way(), 6);
        for (int i = 0; i < 3000 && dig.state() == Tunnel.State.WORKING; i++) w.run(dig.tick(w, true));
        if (dig.state() == Tunnel.State.DONE) digs++;
        else System.out.println("seed " + seed + ": " + dig.why());
    }

    private String told() { return tries + " tries, " + stands + " stood after " + worst + " ticks at most, " + digs + " got out, " + damage + " damage"; }

    /** From ten blocks above the floor on. Lower down there is no room for a block that nothing reaches, so it lands as before. */
    @Test void standsOutOfReachAndDigsOut() {
        for (int wide : new int[]{3, 4, 6}) {
            tries = stands = digs = 0;
            for (long seed = 0; seed < 200; seed++) run(seed, wide, 115 + seed % 4, "0");
            System.out.println(wide + " wide: " + told());
            assertTrue(stands >= tries * 0.9, wide + " wide: " + told());
            assertTrue(digs >= stands * 0.98, wide + " wide: " + told());
        }
        assertTrue(damage < 6, told());
    }

    @Test void whenTheServerRefusesSome() {
        for (long seed = 0; seed < 200; seed++) run(seed, 4, 115 + seed % 3, "3");
        System.out.println("some refused: " + told());
        assertTrue(stands >= tries * 0.6, told());
    }
}
