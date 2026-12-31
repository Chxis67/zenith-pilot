package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

/** Portals on hills, among trees and lakes, from looking for a place in the air to the fire. */
class WildPortalTest {
    private static final int LANDS = 100 * Integer.getInteger("many", 1), STARTS = 10;

    @Test void buildsWhereItLands() {
        int found = 0, none = 0, noFrame = 0, built = 0, longest = 0;
        double blocks = 0;
        Map<String, Integer> failed = new TreeMap<>();
        for (int land = 0; land < LANDS; land++) for (int start = 0; start < STARTS; start++) {
            Hills hills = new Hills(land, land % 2 * 4);
            Random r = new Random(land * 1000L + start);
            Predicate<Cell> good = c -> Frame.near(hills, c, Frame.REACH) != null;
            double x = r.nextDouble(-400, 400), z = r.nextDouble(-400, 400), a = r.nextDouble(6.283);
            var search = new SiteSearch();
            Cell site = null;
            int t = 0;
            // It flies on while it looks, for at most two minutes.
            for (; t < 2400 && site == null; t++) site = search.look(hills, x + Math.cos(a) * 1.5 * (t + 25), z + Math.sin(a) * 1.5 * (t + 25), 450, List.of(), good);
            if (site == null) {
                none++;
                continue;
            }
            found++;
            blocks += t * 1.5;
            longest = Math.max(longest, t);
            World w = new World(hills, r);
            w.stand(site.middleX() + r.nextDouble(-0.6, 0.6), site.y() + 1.01, site.middleZ() + r.nextDouble(-0.6, 0.6));
            for (int i = 0; i < 20; i++) w.run(Act.look(0, 0));
            w.frame = Frame.near(w, Walk.feet(w), Frame.REACH);
            if (w.frame == null) {
                noFrame++;
                continue;
            }
            w.delay = r.nextInt(12);
            Builder b = new Builder(w.frame, start % 2 == 0, 6, start % 5);
            for (int i = 0; i < 6000 && b.state() == Builder.State.WORKING; i++) w.run(b.tick(w, w.alive()));
            if (b.state() == Builder.State.DONE) built++;
            else if (failed.size() < 9) {
                System.out.println("wild: land " + land + " start " + start + " " + b + " " + map(w));
                failed.merge(b.state() + " " + b.why(), 1, Integer::sum);
            }
            assertEquals(30, w.bag.get(Stuff.OBSIDIAN) + w.count(Kind.OBSIDIAN));
            assertTrue(w.worstFall < 3, "fell " + w.worstFall);
        }
        System.out.printf("wild: %d places after %.0f blocks on average (%d at most), %d without, %d without a frame after landing, %d built, not finished %s%n",
            found, blocks / Math.max(1, found), Math.round(longest * 1.5), none, noFrame, built, failed);
        assertTrue(built >= found * 0.99, "built " + built + " of " + found);
    }

    private static String map(World w) {
        StringBuilder s = new StringBuilder("feet " + Walk.feet(w) + " frame " + w.frame + " job " + PortalPlan.next(w, w.frame, Walk.feet(w), false, false));
        for (int off = -1; off <= 1; off++) {
            s.append(" || off ").append(off).append(": ");
            for (int r = 4; r >= -1; r--) {
                for (int c = -1; c < 5; c++) s.append(w.real(w.frame.before(c, r, off)).name(), 0, 2).append(' ');
                s.append("/ ");
            }
        }
        return s.toString();
    }
}
