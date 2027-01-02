package dev.chxis.zenithpilot.trip;

import com.google.gson.Gson;
import dev.chxis.zenithpilot.ground.Arrival.How;
import dev.chxis.zenithpilot.ground.Arrival.Verdict;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.Hollow;
import dev.chxis.zenithpilot.trip.Trip.Do;
import dev.chxis.zenithpilot.trip.Trip.Leg;
import dev.chxis.zenithpilot.trip.Trip.Seen;
import dev.chxis.zenithpilot.trip.Trip.What;
import dev.chxis.zenithpilot.trip.Trip.Work;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

class TripTest {
    private static final int RUNS = 10_000 * Integer.getInteger("many", 1);
    private static final Gson GSON = new Gson();

    /** Only as much of a world as the steps can tell apart. */
    private static final class Fake {
        /** How often it is told that it circled for too long, and where that was the last time. */
        int circles;
        boolean left;
        double leftX, leftZ;

        /** A pair of portals and what is around each. */
        record Pair(double hx, double hz, double nx, double nz, Verdict here, Verdict nether) { }

        final Random r;
        final double badly, failing;
        final List<Pair> portals = new ArrayList<>();
        boolean nether, air = true, inPortal, cooled;
        double x, z;
        /** Nether blocks around the mark that no way leads into. */
        double closed;
        /** Nether blocks around the mark without any place to build. */
        double bare;
        /** The flyer never gives up. */
        boolean wanders;
        /** Where the sea is in the overworld. */
        Coast coast = Coast.NOTHING;
        java.util.function.BiPredicate<Double, Double> under = (ox, oz) -> false;
        int obsidian = 30, join, busy, inside, crossings;
        /** What has nearly run out, and whether there is a place to land for it. */
        String low;
        boolean place = true;
        Pair at;
        Trip trip;
        String file;
        Do doing;
        Work work = Work.BUSY;
        String why;
        final Map<What, Integer> done = new EnumMap<>(What.class);

        Fake(Random r, double badly, double failing) {
            this.r = r;
            this.badly = badly;
            this.failing = failing;
            var s = new Trip.Saved();
            s.x = 100_000;
            s.z = -40_000;
            s.shortest = 10_000;
            file = GSON.toJson(s);
            load();
        }

        /** How often the way on from the first exit is narrow, how that looks, and how often it couldn't fly out of there. */
        double narrow;
        Hollow.View hollow;
        int traps, tunnels, returns;
        Pair came;

        private Hollow.View view() {
            if (r.nextDouble() >= narrow) return new Hollow.View(10, 3, false, null, null);
            var way = r.nextInt(3) == 0 ? null : new Hollow.Way(List.of(new Cell(1, 65, 1), new Cell(2, 65, 1)), 1 + r.nextInt(12), 8);
            return new Hollow.View(r.nextBoolean() ? 4 : 9, r.nextBoolean() ? -1 : 20, r.nextInt(6) == 0, way, r.nextBoolean() ? null : new Cell(1, 65, -1));
        }

        /** How often something is above it where it comes out, and for each such place whether walking (1), digging (2) or only going back helps, or nothing is there to fly with (5). */
        double walled;
        final Map<Double, Integer> needs = new java.util.HashMap<>();

        /** As if it were always close to where it came in, which is the only place where it still turns back. */
        boolean turnsBack;
        Fake turnsBack() {
            turnsBack = true;
            load();
            return this;
        }

        int gates;
        private Pair first() { return portals.stream().filter(p -> trip.saved().entered.away(p.nx, p.nz) < 20).findFirst().orElseThrow(); }

        void load() {
            trip = new Trip(GSON.fromJson(file, Trip.Saved.class), () -> file = GSON.toJson(trip.saved()));
            trip.coast((ox, oz) -> coast.at(ox, oz));
            if (turnsBack) trip.begun = Integer.MAX_VALUE;
            doing = null;
            work = Work.BUSY;
            join = busy = inside = 0;
        }

        Fake copy() {
            Fake f = new Fake(r, badly, failing);
            f.portals.addAll(portals);
            f.nether = nether;
            f.air = air;
            f.inPortal = inPortal;
            f.x = x;
            f.z = z;
            f.obsidian = obsidian;
            f.low = low;
            f.place = place;
            f.closed = closed;
            f.bare = bare;
            f.wanders = wanders;
            f.coast = coast;
            f.under = under;
            f.turnsBack = turnsBack;
            f.narrow = narrow;
            f.hollow = hollow;
            f.came = came;
            f.at = at;
            return f;
        }

        /** Another connection, and now and then the server has forgotten the last while. */
        void cut(Fake before) {
            if (before != null) {
                portals.clear();
                portals.addAll(before.portals);
                nether = before.nether;
                air = before.air;
                inPortal = before.inPortal;
                x = before.x;
                z = before.z;
                obsidian = before.obsidian;
                at = before.at;
            }
            cooled = true;
            load();
        }

        Verdict verdict(boolean inOverworld) {
            if (r.nextDouble() >= badly) return new Verdict(How.GOOD, new Cell(3, 65, 3), "");
            if (r.nextInt(4) == 0) return new Verdict(How.COMPANY, new Cell(1, 65, 1), "something dangerous is near");
            if (inOverworld && r.nextInt(3) == 0) return new Verdict(How.CAVE, new Cell(1, 65, 1), "it came out in a cave");
            return new Verdict(How.BAD, r.nextInt(10) == 0 ? null : new Cell(1, 65, 1), "there is lava", r.nextInt(2) == 0 ? null : new Cell(4, 65, 4));
        }

        void through() {
            nether = !nether;
            x = nether ? at.nx : at.hx;
            z = nether ? at.nz : at.hz;
            inPortal = true;
            cooled = false;
            air = false;
            inside = 0;
            join = 0;
            crossings++;
            came = at;
            hollow = view();
            trip.forget();
            doing = null;
            work = Work.BUSY;
        }

        /** @return the last step, or null while it goes on */
        Do tick() {
            join++;
            if (inPortal && cooled && ++inside >= 80) {
                through();
                return null;
            }
            if (narrow > 0) trip.hollow(nether && !air && join > 60 ? hollow : null);
            if (nether && air && trip.saved().tight && r.nextInt(300) == 0) {
                if (r.nextInt(3) == 0) trip.away();
                else if (!trip.saved().trapped) {
                    trip.trapped();
                    traps++;
                }
            }
            boolean ready = join > 40 && (r.nextInt(10) > 0 || join > 60);
            Verdict v = air || at == null ? air ? null : new Verdict(How.GOOD, new Cell(3, 65, 3), "") : nether ? at.nether : at.here;
            // What is near comes and goes.
            if (v != null && v.how() == How.COMPANY && join % 1000 > 700) v = new Verdict(How.GOOD, new Cell(3, 65, 3), "");
            Do d = trip.tick(new Seen(nether, ready, air, x, z, work, why, v, obsidian, inPortal, low, false));
            if (!d.equals(doing)) {
                doing = d;
                busy = 0;
                work = Work.BUSY;
                done.merge(d.what(), 1, Integer::sum);
            }
            if (work == Work.BUSY) carryOut(d);
            return d.what() == What.FINISH || d.what() == What.STOP ? d : null;
        }

        private void end(Work how, String reason) {
            work = how;
            why = reason;
        }

        private void carryOut(Do d) {
            busy++;
            switch (d.what()) {
                case WAIT -> { }
                case ONWARD -> {
                    assertFalse(nether, "the usual flight in the nether");
                    assertFalse(inPortal, "it can't take off inside a portal");
                    if (at != null && !air && needs.computeIfAbsent(at.hx, k -> r.nextDouble() < walled ? 1 + r.nextInt(5) : 0) > 0) {
                        if (busy > 40) end(needs.get(at.hx) == 5 ? Work.NEVER : Work.FAILED, "something is above it");
                    } else onward();
                }
                case PORTAL -> {
                    if (air) {
                        assertFalse(nether, "landed the wrong way in the nether");
                        onward();
                        if (r.nextInt(200) == 0) {
                            air = false;
                            at = null;
                        }
                        return;
                    }
                    if (busy < 100) return;
                    if (at == null) {
                        if (obsidian < 10) end(Work.NEVER, "obsidian is missing");
                        else if (r.nextDouble() < failing) {
                            obsidian -= r.nextInt(10);
                            end(Work.FAILED, "something is in the way");
                        } else {
                            if (nether) assertFalse(trip.spoiled(x, z), "built at a bad place again");
                            obsidian -= 10;
                            boolean sea = nether && under.test(x * 8, z * 8);
                            at = nether ? new Pair(x * 8 + r.nextInt(-16, 17), z * 8 + r.nextInt(-16, 17), x, z, sea ? new Verdict(How.CAVE, new Cell(1, 65, 1), "it came out in a cave under the sea", null, true) : verdict(true), good()) : new Pair(x, z, x / 8, z / 8, good(), verdict(false));
                            portals.add(at);
                        }
                        return;
                    }
                    if (busy > 200) through();
                }
                case STEP_OUT, BACK -> {
                    assertFalse(air);
                    assertNotNull(d.at());
                    if (busy > 20) inPortal = false;
                    if (busy < 40) return;
                    if (r.nextDouble() < failing / 30) end(Work.FAILED, "it got stuck");
                    else if (d.what() == What.STEP_OUT) {
                        if (!nether && at != null) needs.computeIfPresent(at.hx, (k, n) -> d.text().startsWith("Walking") && n == 1 ? 0 : n);
                        end(Work.DONE, "");
                    }
                    else if (busy > 120) through();
                }
                case TUNNEL -> {
                    assertTrue(nether && !air);
                    assertEquals(hollow.way().start(), d.at());
                    if (busy > 20) inPortal = false;
                    if (busy == 40 && r.nextInt(3) == 0) end(Work.FAILED, "something ran into the tunnel");
                    if (busy <= 200) return;
                    tunnels++;
                    end(Work.DONE, "");
                }
                case RETURN -> {
                    assertTrue(nether && !air);
                    assertNotNull(d.at());
                    // It may have been cut off before it was out.
                    if (busy > 20) inPortal = false;
                    returns++;
                    if (busy < 60) return;
                    end(r.nextInt(200) == 0 ? Work.FAILED : Work.DONE, "there is no way back");
                    // From the end of the tunnel to the first portal, which still burns.
                    if (work == Work.DONE && trip.goesHome() && at == null) at = first();
                }
                case GATE -> {
                    assertTrue(nether && air && trip.goesHome());
                    if (busy < 100) return;
                    if (r.nextInt(3) == 0) end(Work.FAILED, "it got too low");
                    else {
                        air = false;
                        at = null;
                        x = trip.saved().entered.x() + 16;
                        z = trip.saved().entered.z();
                        gates++;
                    }
                }
                case OPEN -> {
                    assertTrue(inPortal && !air);
                    Verdict v = nether ? at.nether : at.here;
                    assertNull(v.out());
                    if (busy < 40) return;
                    if (r.nextInt(3) == 0) end(Work.FAILED, "nothing beside it can be opened safely");
                    else {
                        v = new Verdict(How.BAD, new Cell(1, 65, 1), "there is lava");
                        at = new Pair(at.hx, at.hz, at.nx, at.nz, nether ? at.here : v, nether ? v : at.nether);
                        end(Work.DONE, "");
                    }
                }
                case DIG_UP -> {
                    assertFalse(nether, "digs up in the nether");
                    assertFalse(air);
                    assertNotNull(d.at());
                    if (busy > 20) inPortal = false;
                    // Often it knows at once that there is no way, and sometimes only further up.
                    if (busy == 40 && r.nextInt(4) == 0) end(Work.FAILED, "there is no safe way up");
                    if (busy > 400 && at != null) needs.computeIfPresent(at.hx, (k, n) -> n <= 2 ? 0 : n);
                    if (busy > 400) end(r.nextInt(20) == 0 ? Work.FAILED : Work.DONE, "the way up kept changing");
                }
                case FLY -> {
                    assertTrue(nether, "the nether flight outside of it");
                    assertFalse(inPortal, "it can't take off inside a portal");
                    if (busy < 20) return;
                    air = true;
                    inPortal = false;
                    at = null;
                    double dx = d.x() - x, dz = d.z() - z, far = Math.hypot(dx, dz);
                    double wall = Math.hypot(x - trip.saved().x / 8, z - trip.saved().z / 8);
                    if (closed > 0 && Math.hypot(d.x() - trip.saved().x / 8, d.z() - trip.saved().z / 8) < closed && wall < closed + 10) {
                        if (!wanders && busy > 600) end(Work.FAILED, "Found no way");
                        if (wanders) x -= 5;
                        return;
                    }
                    if (far < 20) end(Work.DONE, "");
                    else if (far < 40 && r.nextDouble() < failing) end(Work.FAILED, "Found no way");
                    else {
                        x += dx / far * 10;
                        z += dz / far * 10;
                    }
                }
                case LAND -> {
                    assertTrue(nether && air);
                    if (busy < 200) return;
                    if (circles > 0) {
                        circles--;
                        trip.farOff();
                        leftX = x;
                        leftZ = z;
                        left = true;
                        end(Work.FAILED, "there is no way down");
                        return;
                    }
                    if (left) assertTrue(Math.hypot(d.x() - leftX, d.z() - leftZ) >= 178, "far from where it circled");
                    if (r.nextDouble() < failing || Math.hypot(d.x() - 12_500, d.z() + 5000) < bare) {
                        end(Work.FAILED, "there is no place");
                        return;
                    }
                    double nx = d.x() + r.nextInt(-20, 21), nz = d.z() + r.nextInt(-20, 21);
                    if (!trip.fits(nx, nz)) return;
                    x = nx;
                    z = nz;
                    air = false;
                }
                case SETTLE -> {
                    assertTrue(nether && air);
                    if (d.at() != null) {
                        assertTrue(trip.saved().trapped);
                        if (busy > 100 && r.nextInt(100) == 0) {
                            air = false;
                            at = came;
                        }
                        if (busy >= 600) end(Work.FAILED, "no good place was found");
                        return;
                    }
                    assertNotNull(trip.saved().low);
                    if (place && busy > 200) air = false;
                    else if (busy > 1150) end(Work.FAILED, "no good place was found");
                }
                case FINISH -> {
                    assertFalse(nether, "it would fall in the nether");
                    assertTrue(air, "it is over before it flies");
                }
                case STOP -> { }
            }
        }

        private Verdict good() { return new Verdict(How.GOOD, new Cell(3, 65, 3), ""); }

        private void onward() {
            air = true;
            inPortal = false;
            at = null;
            double dx = 100_000 - x, dz = -40_000 - z, far = Math.hypot(dx, dz);
            if (far > 20) {
                x += dx / far * 10;
                z += dz / far * 10;
            }
        }
    }

    /** The land around where it came out takes 4 to 10 s. It is shut in, and only the measurement can tell. */
    @Test void waitsForLandThatArrivesLate() {
        for (int late = 80; late <= 200; late += 20) {
            Trip trip = arrives();
            Do d = null;
            for (int i = 0; i <= late + 60; i++) {
                trip.hollow(i < late + 40 ? null : SHUT);
                d = trip.tick(at(Work.BUSY));
                if (d.what() != What.WAIT) break;
            }
            assertEquals(What.BACK, d.what(), "land after " + late);
            assertEquals(new Cell(1, 65, 1), d.at());
        }
    }

    /** No answer at all, so it steps out. It is too tight to fly there, and then the answer does come. */
    @Test void goesBackWhenTheAnswerComesAfterItSteppedOut() {
        Trip trip = arrives();
        Do d = null;
        int waited = 0;
        do {
            trip.hollow(null);
            d = trip.tick(at(Work.BUSY));
        } while (d.what() == What.WAIT && ++waited <= Trip.LOOKS + 100);
        assertEquals(What.STEP_OUT, d.what());
        for (int i = 0; i < 3 && d.what() != What.FLY; i++) d = trip.tick(new Seen(true, true, false, 0, 0, Work.DONE, "", new Verdict(How.GOOD, new Cell(3, 65, 3), ""), 40, false, null, false));
        assertEquals(What.FLY, d.what());
        assertTrue(trip.tooTight(false));
        for (int i = 0; i < 60; i++) {
            trip.hollow(i < 30 ? null : SHUT);
            d = trip.tick(new Seen(true, true, false, 0, 0, Work.BUSY, "", new Verdict(How.GOOD, new Cell(3, 65, 3), ""), 40, false, null, false));
            assertTrue(d.what() == What.WAIT || d.what() == What.BACK, d.toString());
        }
        assertEquals(What.BACK, d.what());
    }

    /** Lava runs in while it steps out. The portal still burns and nobody is hurt, so that is no end. */
    @Test void goesBackWhenItCannotStepOut() {
        var lava = new Verdict(How.BAD, new Cell(1, 65, 1), "lava or fire is at the portal");
        for (boolean steps : new boolean[] {false, true}) {
            Trip trip = stepsOut();
            // Still in the portal, or beside it already.
            assertEquals(new Do(What.BACK, new Cell(1, 65, 1), 0, 0, "Going back, because lava or fire is at the portal"), trip.tick(new Seen(true, true, false, 0, 0, Work.FAILED, "", lava, 40, !steps, null, false)));
        }
    }

    /** The way out is there again, or the place looks good and it doesn't work all the same. */
    @Test void triesToStepOutAgainAndThenGoesBack() {
        Trip trip = stepsOut();
        for (int i = 1; i < 3; i++) assertEquals(What.STEP_OUT, trip.tick(at(Work.FAILED)).what());
        Do d = trip.tick(at(Work.FAILED));
        assertEquals(What.BACK, d.what(), d.toString());
        assertEquals("Going back, because it couldn't get out of the portal", d.text());
    }

    /** The way out was measured before the lava came, so the new look tells where to go. */
    @Test void stepsOutOnTheOtherSideAfterItFailed() {
        Do d = stepsOut().tick(new Seen(true, true, false, 0, 0, Work.FAILED, "", new Verdict(How.GOOD, new Cell(3, 65, -3), ""), 40, true, null, false));
        assertEquals(new Do(What.STEP_OUT, new Cell(3, 65, -3), 0, 0, "Stepping out of the portal in the nether"), d);
    }

    /** Only without a way back, and only after some tries, it is the end. */
    @Test void endsWhenItCannotStepOutAndCannotGoBack() {
        for (Verdict v : List.of(new Verdict(How.GOOD, new Cell(3, 65, 3), ""), new Verdict(How.BAD, new Cell(1, 65, 1), "lava or fire is at the portal", new Cell(4, 65, 4)), new Verdict(How.BAD, null, "the portal is closed in"))) {
            Trip trip = stepsOut();
            Do d = null;
            int i = 0;
            for (; i < 400 && (d == null || d.what() != What.STOP); i++) d = trip.tick(new Seen(true, true, false, 0, 0, d != null && d.what() == What.WAIT ? Work.BUSY : Work.FAILED, "", v, 40, false, null, false));
            assertEquals(What.STOP, d.what(), v + " " + d);
        }
    }

    private static Trip stepsOut() {
        Trip trip = arrives();
        trip.hollow(WIDE);
        Do d = trip.tick(at(Work.BUSY));
        for (int i = 0; i < 100 && d.what() == What.WAIT; i++) d = trip.tick(at(Work.BUSY));
        assertEquals(What.STEP_OUT, d.what(), d.toString());
        return trip;
    }

    private static Seen on(Work work) { return new Seen(true, true, false, 0, 0, work, "", new Verdict(How.GOOD, new Cell(3, 65, 3), ""), 40, false, null, false); }
    private static Seen up(Work work) { return new Seen(true, true, true, 0, 0, work, "", null, 40, false, null, false); }
    private static Trip inTheAir() {
        Trip trip = arrives();
        trip.saved().leg = Trip.Leg.FLY;
        trip.saved().beside = new Cell(1, 65, 1);
        trip.saved().entered = new Trip.Spot(0, 0);
        assertEquals(What.FLY, trip.tick(up(Work.BUSY)).what());
        assertTrue(trip.tooTight(true));
        assertEquals(What.PERCH, trip.tick(up(Work.BUSY)).what());
        assertEquals(What.PERCH, trip.tick(up(Work.BUSY)).what());
        return trip;
    }

    /** It is too tight to fly, and monsters are on the floor. From a block in the air it digs, also right beside the portal. */
    @Test void digsFromABlockInTheAir() {
        Trip trip = inTheAir();
        trip.hollow(null);
        var way = new Hollow.Way(List.of(new Cell(0, 70, 0), new Cell(1, 70, 0)), 1, 2);
        assertEquals(What.WAIT, trip.tick(on(Work.BUSY)).what());
        trip.hollow(new Hollow.View(9, -1, true, way, new Cell(0, 70, 0)));
        assertEquals(What.TUNNEL, trip.tick(on(Work.BUSY)).what());
        assertEquals(What.TUNNEL, trip.tick(on(Work.BUSY)).what());
        assertEquals(What.FLY, trip.tick(on(Work.DONE)).what());
        assertFalse(trip.saved().perched || trip.saved().digging || trip.saved().trapped);
    }

    /** 24 blocks from the portal, after the tunnel and a hop that was too tight again, with monsters in the cave. */
    private static Seen farOff(Work work, How how) { return new Seen(true, true, false, 23, -8, work, "It couldn't get out of the portal", new Verdict(how, new Cell(24, 65, -8), "monsters are in the cave that it would fly through"), 53, false, null, false); }
    private static Trip afterTheTunnel() {
        Trip trip = inTheAir();
        trip.hollow(new Hollow.View(10, -1, true, new Hollow.Way(List.of(new Cell(0, 70, 0), new Cell(23, 65, -8)), 5, 11), new Cell(0, 70, 0)));
        assertEquals(What.TUNNEL, trip.tick(on(Work.BUSY)).what());
        assertEquals(What.FLY, trip.tick(farOff(Work.DONE, How.GOOD)).what());
        assertEquals(What.FLY, trip.tick(new Seen(true, true, true, 23, -8, Work.BUSY, "", null, 53, false, null, false)).what());
        assertTrue(trip.tooTight(false));
        return trip;
    }
    private static Do soon(Trip trip, How how) {
        Do d = null;
        for (int i = 0; i < 300 && (d == null || d.what() == What.WAIT); i++) d = trip.tick(farOff(Work.BUSY, how));
        return d;
    }

    /** It took one step toward the portal, which was 24 blocks away, and logged out for good because that didn't work. */
    @Test void fromFarOffItDoesNotJustStepBackIntoThePortal() {
        for (How how : List.of(How.COMPANY, How.BAD)) {
            Trip trip = afterTheTunnel();
            var way = new Hollow.Way(List.of(new Cell(23, 65, -8), new Cell(28, 65, -8)), 0, 0);
            trip.hollow(new Hollow.View(14, -1, true, way, null));
            for (int i = 0; i < 2; i++) {
                Do d = i == 0 ? soon(trip, how) : trip.tick(farOff(Work.FAILED, how));
                assertEquals(What.TUNNEL, d.what(), d.toString());
            }
            // That was the third one. Now the way back, on foot and not in one step.
            Do d = trip.tick(farOff(Work.FAILED, how));
            assertEquals(new Do(What.RETURN, new Cell(1, 65, 1), 0, 0, "Going back to the portal"), d);
            assertEquals(What.RETURN, trip.tick(farOff(Work.BUSY, how)).what());
            assertEquals(What.BACK, trip.tick(on(Work.DONE)).what());
            trip = afterTheTunnel();
            trip.hollow(new Hollow.View(14, -1, true, null, null));
            assertEquals(What.RETURN, soon(trip, how).what());
            // And when that is no way either, it tries to fly once more before it ends.
            assertEquals(What.FLY, trip.tick(farOff(Work.FAILED, how)).what());
            assertFalse(trip.tooTight(false), "it has tried all of it");
        }
    }

    /** What the ground and the flight answer to each step at one place. It never gets anywhere there. */
    private interface Answer { Work to(What what, int nth); }

    /** @return how many ticks it takes until it stops, or -1 */
    private static int ends(Trip trip, Verdict v, Hollow.View hollow, boolean in, boolean tight, int login, int lasts, int most, Answer answer, List<Do> did) {
        Do d = null;
        int since = 0, nth = 0;
        for (int i = 0; i < most; i++) {
            if (login > 0 && i % login == login - 1) {
                trip.joined();
                d = null;
            }
            Work w = d == null || d.what() == What.WAIT || ++since < lasts ? Work.BUSY : answer.to(d.what(), nth);
            if (d != null && d.what() == What.FLY && w == Work.FAILED && tight && trip.tooTight(false)) w = Work.BUSY;
            trip.hollow(hollow);
            Do next = trip.tick(new Seen(true, true, false, 0, 0, w, "it didn't work", v, 53, in, null, trip.circles()));
            if (next.what() == What.STOP) return i;
            if (!next.equals(d)) {
                did.add(next);
                since = 0;
                nth++;
            }
            d = next;
        }
        return -1;
    }

    /**
     * 40 minutes beside the first portal. Its own walls were on the other side of it, where it wanted to go back from, so that failed.
     * The step to where there is room worked at once, because it stood there, the flight was too tight, and it began again.
     */
    @Test void goesBackFromTheSideItStandsOn() {
        Cell other = new Cell(1, 65, -1), here = new Cell(1, 65, 1);
        var v = new Verdict(How.BAD, here, "lava or fire is at the portal", here);
        Trip trip = new Trip(new Trip.Saved(), () -> { });
        trip.saved().x = 100_000;
        trip.saved().leg = Leg.IN;
        trip.saved().beside = other;
        trip.saved().trapped = true;
        List<Do> did = new ArrayList<>();
        ends(trip, v, SHUT, false, true, 0, 2, 200, (what, n) -> Work.FAILED, did);
        assertEquals(List.of(other, here), did.stream().filter(d -> d.what() == What.BACK).map(Do::at).limit(2).toList(), did.toString());
        // And when that doesn't work either, as in the log: every step out works, and it stays where it is.
        for (int login : new int[] {0, 400}) {
            trip = new Trip(new Trip.Saved(), () -> { });
            trip.saved().x = 100_000;
            trip.saved().leg = Leg.IN;
            trip.saved().beside = other;
            trip.saved().trapped = true;
            did.clear();
            int ticks = ends(trip, v, SHUT, false, true, login, 20, 6000, (what, n) -> what == What.STEP_OUT ? Work.DONE : Work.FAILED, did);
            assertTrue(ticks > 0, "login " + login + ": " + did);
        }
    }

    /** Whatever the steps are that lead nowhere: it ends, also when it logs in again in between. */
    @Test void noStepGoesOnForEver() {
        Cell out = new Cell(1, 65, 1), far = new Cell(4, 65, 4);
        var way = new Hollow.Way(List.of(new Cell(1, 65, 1), new Cell(6, 65, 1)), 5, 11);
        var verdicts = List.of(new Verdict(How.GOOD, far, ""), new Verdict(How.BAD, out, "lava or fire is at the portal", far), new Verdict(How.BAD, out, "there is no room to take off"),
            new Verdict(How.BAD, null, "the portal is closed in"), new Verdict(How.COMPANY, out, "something dangerous is near"), new Verdict(How.BAD, out, "lava", far, false, true));
        var hollows = new ArrayList<>(List.of(SHUT, WIDE, new Hollow.View(5, -1, true, way, out)));
        hollows.add(null);
        int longest = 0, slowest = 0, all = 0;
        for (What one : What.values()) for (int mode = 0; mode < 4; mode++) for (Verdict v : verdicts) for (Hollow.View h : hollows)
            for (Leg leg : List.of(Leg.IN, Leg.FLY, Leg.LAST)) for (boolean in : new boolean[] {true, false}) for (int login : new int[] {0, 2000}) {
                int how = mode;
                Random r = new Random(all);
                Trip trip = looking(leg);
                trip.saved().x = leg == Leg.LAST ? 0 : 100_000;
                trip.saved().beside = r.nextBoolean() ? new Cell(1, 65, -1) : null;
                trip.saved().trapped = r.nextBoolean();
                List<Do> did = new ArrayList<>();
                int ticks = ends(trip, v, h, in, r.nextBoolean(), login, 1 + r.nextInt(40), 40_000, (what, n) -> switch (how) {
                    case 0 -> Work.FAILED;
                    case 1 -> what == one ? Work.FAILED : Work.DONE;
                    case 2 -> what == one ? Work.DONE : Work.FAILED;
                    default -> r.nextBoolean() ? Work.DONE : Work.FAILED;
                }, did);
                String which = one + " mode " + mode + " " + v + " " + h + " " + leg + " in " + in + " login " + login;
                assertTrue(ticks >= 0, () -> which + ": " + did.stream().map(d -> d.what() + " " + d.text()).limit(25).toList() + " of " + did.size());
                // Only when nobody ever measures how wide it is there, and that waits 30 s each time, it takes longer.
                if (h != null) longest = Math.max(longest, ticks);
                else slowest = Math.max(slowest, ticks);
                all++;
            }
        System.out.println("the longest of " + all + " took " + longest / 20 + " s, and without a measurement " + slowest / 20 + " s");
        assertTrue(longest < 6000 && slowest < 24_000, longest + " and " + slowest);
    }

    /** What counts is where it stands, not what it remembers. */
    @Test void leavesNoPortalThatItIsNotIn() {
        for (boolean in : new boolean[] {true, false}) {
            Trip trip = looking(Leg.FLY);
            trip.saved().leave = true;
            trip.saved().x = 100_000;
            Do d = trip.tick(new Seen(true, true, false, 0, 0, Work.BUSY, "", new Verdict(How.GOOD, new Cell(3, 65, 3), ""), 40, in, null, false));
            assertEquals(in ? What.STEP_OUT : What.FLY, d.what(), d.toString());
            assertEquals(in, trip.saved().leave);
        }
    }

    /** With no way to dig it doesn't walk off the block. It flies once more, and lands beside the portal when it can't get a block. */
    @Test void leavesTheBlockOnlyThroughTheAir() {
        Trip trip = inTheAir();
        trip.hollow(new Hollow.View(9, -1, true, null, new Cell(0, 70, 0)));
        assertEquals(What.FLY, trip.tick(on(Work.BUSY)).what());
        assertFalse(trip.tooTight(true), "it has tried all of it");
        trip = inTheAir();
        perches(trip, 2);
        assertEquals(What.SETTLE, trip.tick(up(Work.FAILED)).what());
    }

    /** Fails that often more, and each time it is another order, or nobody would begin it again. */
    private static void perches(Trip trip, int more) {
        Do before = trip.tick(up(Work.BUSY));
        for (int i = 0; i < more; i++) {
            Do next = trip.tick(up(Work.FAILED));
            assertEquals(What.PERCH, next.what(), "try " + (i + 2));
            assertNotEquals(before, next);
            assertEquals(next, trip.tick(up(Work.BUSY)));
            before = next;
        }
    }

    /** From a tunnel, from the air, from another tunnel: each kind begins anew, but together it ends. */
    @Test void doesNotComeBackForEverFromTwoPlaces() {
        Trip trip = inTheAir();
        int back = 0;
        while (back < 40 && (back % 3 == 2 ? trip.leavesFlight(0, 0) : trip.leaves(back % 2 * 60, 0, true))) back++;
        assertEquals(6, back);
        trip.again();
        assertTrue(trip.leaves(0, 0, true));
        for (int i = 0; i < 20; i++) assertTrue(trip.leaves(1000 * i, 0, true), "it gets on");
    }

    /** Carried in fast it doesn't get the first block under itself. The second time it is slow already. */
    @Test void triesTheBlockInTheAirAgain() {
        Trip trip = inTheAir();
        perches(trip, 1);
        trip.hollow(null);
        assertEquals(What.WAIT, trip.tick(on(Work.BUSY)).what());
        var way = new Hollow.Way(List.of(new Cell(0, 70, 0), new Cell(1, 70, 0)), 1, 2);
        trip.hollow(new Hollow.View(9, -1, true, way, new Cell(0, 70, 0)));
        assertEquals(What.TUNNEL, trip.tick(on(Work.BUSY)).what());
    }

    /** Far from the portal there is nowhere to land again. Three tries, then it flies once more, and after that it is over. */
    @Test void endsWhenNoBlockInTheAirWorks() {
        Trip trip = inTheAir();
        trip.saved().beside = null;
        trip.saved().x = 80_000;
        trip.saved().entered = new Trip.Spot(-3000, 0);
        trip.saved().settled = 1;
        perches(trip, 2);
        Do d = trip.tick(up(Work.FAILED));
        assertEquals(What.FLY, d.what());
        assertFalse(trip.tooTight(true));
        for (int i = 0; i < 40 && d.what() == What.FLY; i++) d = trip.tick(up(Work.FAILED));
        assertEquals(What.STOP, d.what(), d.text());
        assertEquals(Trip.NO_WAY_OUT, d.text());
        // It comes back there, and then it is slow.
        int outs = trip.saved().flightOuts;
        assertTrue(trip.leavesFlight(0, 0));
        trip.later();
        trip.joined();
        assertEquals(outs + 1, trip.saved().flightOuts, "it still knows how often");
        d = trip.tick(up(Work.BUSY));
        assertEquals(What.FLY, d.what(), d.toString());
        assertTrue(trip.tooTight(true));
        d = trip.tick(up(Work.BUSY));
        assertEquals(What.PERCH, d.what(), d.toString());
    }

    /** Neither the next place nor the way back leads to where it was too narrow. */
    @Test void keepsAwayFromTightPlaces() {
        Trip trip = arrives();
        trip.saved().leg = Trip.Leg.FLY;
        trip.saved().entered = new Trip.Spot(0, 0);
        double x = 100_000 / 8.0, z = -40_000 / 8.0;
        trip.tight((a, b) -> Math.hypot(a - x, b - z) < 100);
        Do d = trip.tick(up(Work.BUSY));
        assertEquals(What.FLY, d.what());
        assertTrue(Math.hypot(d.x() - x, d.z() - z) >= 100, d.toString());
        assertFalse(trip.fits(x, z));
    }

    private static final Hollow.View WIDE = new Hollow.View(15, 0, false, null, new Cell(3, 65, 3));

    private static Trip looking(Leg leg) {
        var s = new Trip.Saved();
        s.x = s.z = leg == Leg.GOING ? 100_000 : 0;
        s.shortest = 1000;
        s.leg = leg;
        if (leg == Leg.LAST) s.entered = s.nearest = new Trip.Spot(3000, 0);
        Trip t = new Trip(s, () -> { });
        t.blocks(64, 64);
        return t;
    }
    private static Seen seen(boolean nether, boolean air, double x, double z, Work work) { return new Seen(nether, true, air, x, z, work, "", air ? null : new Verdict(How.GOOD, new Cell(3, 65, 3), ""), 64, false, null, false); }

    /** Wherever it goes it comes down too close to the bad place and leaves. Once it did that forever at one spot. */
    @Test void leavesTheSamePlaceThreeTimesAtMost() {
        Trip t = looking(Leg.LAST);
        t.saved().spoiledNether.add(new Trip.Spot(50, 0));
        Map<Trip.Spot, Integer> times = new java.util.HashMap<>();
        Do d = null;
        int downs = 0;
        for (; downs < 200; downs++) {
            Trip.Spot g = t.goal();
            d = t.tick(seen(true, true, g.x(), g.z(), Work.BUSY));
            if (d.what() != What.LAND) break;
            g = t.goal();
            Trip.Spot at = g, bad = t.saved().spoiledNether.stream().min(java.util.Comparator.comparingDouble(p -> p.away(at.x(), at.z()))).orElseThrow();
            double k = 30 / Math.max(1, bad.away(g.x(), g.z()));
            double x = bad.x() + (g.x() - bad.x()) * k, z = bad.z() + (g.z() - bad.z()) * k;
            d = t.tick(seen(true, false, x, z, Work.BUSY));
            times.merge(new Trip.Spot(Math.round(x), Math.round(z)), 1, Integer::sum);
            if (d.what() != What.FLY) break;
        }
        assertTrue(times.values().stream().allMatch(n -> n <= 3), times.toString());
        assertTrue(downs < 60, downs + " times down, " + d);
        assertTrue(d.what() == What.SETTLE || d.what() == What.STOP, d.toString());
    }

    @Test void goesOnWithoutTheNetherAfterThreeTimesAtOnePlace() {
        Trip t = looking(Leg.GOING);
        t.saved().spoiledHere.add(new Trip.Spot(300, 0));
        for (int i = 1; i <= 3; i++) {
            t.tick(seen(false, true, 700, 0, Work.BUSY));
            Do d = t.tick(seen(false, false, 600, i, Work.BUSY));
assertEquals(What.ONWARD, d.what());
            assertEquals(i == 3, t.saved().ends != null);
        }
    }

    /** What pushes it off isn't its own choice, and monsters are counted where it leaves because of them. */
    @Test void onlyItsOwnChoiceCounts() {
        Trip t = looking(Leg.LAST);
        for (int i = 0; i < 9; i++) {
            assertEquals(What.LAND, t.tick(seen(true, true, 0, 0, Work.BUSY)).what());
            assertEquals(What.PORTAL, t.tick(seen(true, false, 0, 0, Work.BUSY)).what());
        }
        assertTrue(t.saved().lefts.isEmpty() && t.saved().spoiledNether.isEmpty());
        for (int i = 1; i <= 6; i++) {
            t.saved().steps.clear(); // it flew somewhere in between
            t.tick(seen(true, true, 0, 0, Work.BUSY));
            t.saved().leg = Leg.LAST;
            t.fled();
            assertEquals(What.FLY, t.tick(seen(true, false, 0, 0, Work.BUSY)).what());
            assertEquals(i, t.saved().failed);
        }
    }

    @Test void keepsEnoughForTheWayBack() {
        Trip t = looking(Leg.LAST);
        t.saved().failed = 1;
        t.enough(far -> true);
        assertEquals(What.LAND, t.tick(seen(true, true, 0, 0, Work.BUSY)).what());
        t.enough(far -> false);
        assertEquals(What.LAND, t.tick(seen(true, true, 0, 0, Work.BUSY)).what(), "the first portal is too far away");
        t = looking(Leg.LAST);
        t.begun = 4000;
        t.saved().failed = 1;
        assertEquals(What.LAND, t.tick(seen(true, true, 0, 0, Work.BUSY)).what());
        t.enough(far -> false);
        assertEquals(What.FLY, t.tick(seen(true, true, 0, 0, Work.BUSY)).what());
        assertTrue(t.goesHome());
        // It never was enough for that, so it goes on looking.
        t = looking(Leg.LAST);
        t.saved().failed = 1;
        t.enough(far -> false);
        for (int i = 0; i < 5; i++) assertEquals(What.LAND, t.tick(seen(true, true, 0, 0, Work.BUSY)).what());
    }

    @Test void readsAnOlderFile() {
        var old = GSON.toJsonTree(new Trip.Saved()).getAsJsonObject();
        for (String name : List.of("lefts", "outside", "outsideSince")) assertNotNull(old.remove(name), name);
        var s = GSON.fromJson(old, Trip.Saved.class);
        assertTrue(s.valid() && s.lefts.isEmpty() && s.outside.isEmpty());
    }

    private static final Hollow.View SHUT = new Hollow.View(3, -1, true, null, new Cell(1, 65, 1));
    private static Seen at(Work work) { return new Seen(true, true, false, 0, 0, work, "", new Verdict(How.GOOD, new Cell(3, 65, 3), ""), 40, true, null, false); }
    private static Trip arrives() {
        var s = new Trip.Saved();
        s.x = 100_000;
        s.z = -40_000;
        s.shortest = 10_000;
        s.leg = Trip.Leg.GOING;
        return new Trip(s, () -> { });
    }

    /** Out of narrow places it digs, goes back a few times or flies, and it always gets on. */
    @Test void getsOutOfNarrowPlaces() {
        Map<String, Integer> ends = new TreeMap<>();
        int traps = 0, tunnels = 0, returns = 0;
        for (int seed = 0; seed < 2000; seed++) {
            Fake f = new Fake(new Random(seed), seed % 2 == 0 ? 0 : 0.2, 0);
            f.narrow = 0.8;
            f.obsidian = 40;
            Do d = run(f, seed % 4 == 0 ? 0.0003 : 0, 200_000);
            assertNotNull(d, "seed " + seed + " never ended");
            assertTrue(f.trip.saved().hollows <= Hollow.BACKS);
            traps += f.traps;
            tunnels += f.tunnels;
            returns += f.returns / 60;
            ends.merge(d.what() == What.FINISH ? "finished" : d.text(), 1, Integer::sum);
        }
        System.out.println("narrow places: " + ends + ", " + traps + " times trapped, " + tunnels + " tunnels, " + returns + " times back on foot");
        assertTrue(ends.get("finished") > 1900);
    }

    /** After circling for too long it goes out of sight, and the trip still ends as usual. */
    @Test void looksFarAwayAfterCirclingForTooLong() {
        for (int circles = 1; circles <= 4; circles++) for (int seed = 0; seed < 20; seed++) {
            Fake f = new Fake(new Random(seed), 0, 0);
            f.circles = circles;
            Do d = run(f, 0, 200_000);
            assertNotNull(d);
            assertEquals(What.FINISH, f.done.containsKey(What.FINISH) ? What.FINISH : d.what(), d.text());
            assertEquals(0, f.circles);
        }
    }

    private static Do run(Fake f, double cuts, int longest) {
        Fake before = null;
        for (int t = 0; t < longest; t++) {
            if (f.r.nextInt(3000) == 0) before = f.copy();
            if (f.r.nextDouble() < cuts) f.cut(before != null && f.r.nextInt(3) == 0 ? before : null);
            Do d = f.tick();
            if (d != null) return d;
        }
        return null;
    }

    /** It must not stand there for good when it can't take off where it came out. */
    @Test void getsAwayWhereItCantTakeOff() {
        int through = 0, stopped = 0, needless = 0;
        for (int run = 0; run < 2000; run++) {
            Fake f = new Fake(new Random(run), 0, 0);
            f.walled = 0.6;
            Do d = run(f, run % 2 == 0 ? 0 : 0.0003, 200_000);
            assertNotNull(d, "run " + run + " never ends: " + f.doing + " " + f.file);
            if (d.what() == What.FINISH) through++;
            else {
                assertTrue(d.text().endsWith("it can't take off: something is above it"), "run " + run + " " + d.text());
                stopped++;
            }
            // Digging fails now and then, and after three exits it stays there.
            if (d.what() == What.STOP && f.needs.values().stream().noneMatch(n -> n > 2)) needless++;
        }
        System.out.println(through + " through, " + stopped + " stopped, of those " + needless + " that could have gone on");
        assertTrue(through > 1500, through + " through");
        assertTrue(needless < 60, needless + " that could have gone on");
    }

    /** The last bit costs more in here than outside, so it doesn't look for a way there for minutes. */
    @Test void givesUpSoonCloseToTheMark() {
        Fake f = new Fake(new Random(3), 0, 0);
        f.closed = 120;
        f.wanders = true;
        int looked = 0;
        for (int t = 0; t < 100_000 && f.trip.saved().settled == 0; t++) {
            assertNull(f.tick());
            if (f.air && f.nether && Math.hypot(f.x - 12_500, f.z + 5000) < 140) looked++;
        }
        assertEquals(1, f.trip.saved().settled);
        assertTrue(looked < 1200, looked + " ticks");
        assertTrue(f.trip.goal().away(12_500, -5000) < 140, "not where it was nearest");
        assertEquals(What.FINISH, run(f, 0, 60_000).what());
    }

    @Test void withoutTrouble() {
        Fake f = new Fake(new Random(1), 0, 0);
        Do d = run(f, 0, 60_000);
        assertNotNull(d);
        assertEquals(What.FINISH, d.what(), d.text());
        assertEquals(2, f.crossings);
        assertEquals(10, f.obsidian);
        assertTrue(Math.hypot(f.x - 100_000, f.z + 40_000) < 1000);
        assertEquals(Map.of(What.PORTAL, 2, What.WAIT, 2, What.STEP_OUT, 2, What.FLY, 1, What.LAND, 1, What.ONWARD, 1, What.FINISH, 1), f.done);
    }

    /** No way to the mark: it comes out where it was nearest, or where it came in when that was hardly nearer. */
    @Test void closedIn() {
        for (int run = 0; run < 400; run++) {
            Fake f = new Fake(new Random(run), 0, 0);
            f.closed = 400;
            f.wanders = run % 3 == 0;
            Do d = run(f, run % 2 == 0 ? 0 : 1.0 / 3000, 400_000);
            assertNotNull(d, "run " + run + " never ended: " + f.file + " " + f.doing);
            assertEquals(What.FINISH, d.what(), "run " + run + " " + d.text());
            assertFalse(f.nether);
        }
    }

    /** A mark in the sea with an island some way off: it comes out on the island. Known at the start, or only after coming out under the sea. */
    @Test void comesOutOnLand() {
        for (int run = 0; run < 400; run++) {
            Fake f = new Fake(new Random(run), 0, run % 4 * 0.1);
            double a = run * 0.7, ix = 100_000 + Math.sin(a) * 600, iz = -40_000 + Math.cos(a) * 600;
            boolean early = run % 2 == 0;
            f.obsidian = 60;
            f.coast = (x, z) -> !early && f.trip.saved().badExits == 0 && f.trip.saved().leg != Leg.OUT ? Coast.Is.UNKNOWN : Math.hypot(x - ix, z - iz) < 300 ? Coast.Is.LAND : Coast.Is.SEA;
            // The sea is there whether the map knows it or not.
            f.under = (x, z) -> Math.hypot(x - ix, z - iz) >= 300;
            Do d = run(f, run % 3 == 0 ? 1.0 / 3000 : 0, 400_000);
            assertNotNull(d, "run " + run + " never ended: " + f.file + " " + f.doing);
            if (d.text().contains("got stuck") || d.text().contains("couldn't get out")) continue;
            assertEquals(What.FINISH, d.what(), "run " + run + " " + d.text() + " " + f.file);
            assertTrue(f.crossings <= (early ? 2 : 4) || f.trip.saved().failed >= 6 || f.trip.saved().settled > 0 || run % 3 == 0, "run " + run + " " + f.crossings + " " + f.file);
        }
    }

    /** The mark is on land, and the first portal led under the sea beside it. The next one is on the other side of the mark. */
    @Test void goesToTheOtherSideOfTheMarkAfterTheSea() {
        for (int run = 0; run < 200; run++) {
            Fake f = new Fake(new Random(run), 0, 0);
            double a = run * 0.7;
            f.obsidian = 60;
            f.trip.saved().goal = new Trip.Spot(12_500 + Math.sin(a) * 96, -5_000 + Math.cos(a) * 96);
            f.under = (x, z) -> (x - 100_000) * Math.sin(a) + (z + 40_000) * Math.cos(a) > 350;
            Do d = run(f, 0, 400_000);
            assertNotNull(d, "run " + run + " never ended: " + f.file + " " + f.doing);
            assertEquals(What.FINISH, d.what(), "run " + run + " " + d.text() + " " + f.file);
            assertTrue(f.trip.saved().seas.size() <= 1 && !f.trip.saved().home, "run " + run + " " + f.crossings + " " + f.file);
        }
    }

    /** Something took the obsidian in the nether. It doesn't look for a place then. Close to the first portal it goes back at once, and further away it lands. */
    @Test void turnsAroundWithoutObsidian() {
        Trip.Saved s = new Trip.Saved();
        s.x = 8000;
        s.leg = Trip.Leg.LAST;
        s.entered = s.nearest = new Trip.Spot(600, 0);
        s.goal = new Trip.Spot(1000, 0);
        Trip far = new Trip(s, () -> { });
        far.blocks(9, 64);
        assertEquals(What.SETTLE, far.tick(new Seen(true, true, true, 990, 0, Work.BUSY, "", null, 9, false, null, false)).what());
        s = new Trip.Saved();
        s.x = 8000;
        s.leg = Trip.Leg.LAST;
        s.entered = s.nearest = new Trip.Spot(700, 0);
        s.goal = new Trip.Spot(1000, 0);
        Trip t = new Trip(s, () -> { });
        t.blocks(9, 64);
        Do d = t.tick(new Seen(true, true, true, 990, 0, Work.BUSY, "", null, 9, false, null, false));
        assertEquals(What.FLY, d.what());
        assertEquals(700, d.x());
        assertTrue(t.goesHome());
        assertTrue(t.news().contains("too few blocks"));
    }

    /** With no way home either, it lands before it leaves, also after a login in the air, and says what is true there. */
    @Test void landsBeforeItLeavesWithoutObsidian() {
        Trip.Saved s = new Trip.Saved();
        s.x = 8000;
        s.leg = Trip.Leg.LAST;
        s.entered = s.nearest = new Trip.Spot(0, 0);
        s.goal = new Trip.Spot(1000, 0);
        for (int login = 0; login < 3; login++) {
            Trip t = new Trip(s, () -> { });
            t.enough(far -> false);
            t.blocks(3, 0);
            for (int i = 0; i < 50; i++) assertEquals(What.SETTLE, t.tick(new Seen(true, true, true, 990, 0, Work.BUSY, "", null, 3, false, null, false)).what(), "login " + login);
            // Kicked there, it goes on the same way.
        }
        Trip t = new Trip(s, () -> { });
        t.enough(far -> false);
        t.blocks(3, 0);
        Do d = null;
        int stops = 0;
        for (int i = 0; i < 100; i++) {
            d = t.tick(new Seen(true, true, false, 990, 0, Work.BUSY, "", null, 3, false, null, false));
            if (d.what() == What.STOP) stops++;
        }
        assertEquals(What.STOP, d.what());
        assertTrue(stops > 50);
        assertTrue(d.text().contains("missing: 7 obsidian and 6 other full blocks"), d.text());
        assertTrue(d.text().contains("It stands in the nether"), d.text());
    }

    /** Only with plenty of everything, and never near the health at which it logs out. */
    @Test void looksOnForAPlaceToLandOnlyWithPlenty() {
        assertTrue(Trip.looksOn(true, 20, 8, 700, 1600));
        assertTrue(Trip.looksOn(true, 14, 8, 150, 400));
        assertFalse(Trip.looksOn(false, 20, 8, 700, 1600), "a totem went off, or there are too few");
        assertFalse(Trip.looksOn(true, 13.9f, 8, 700, 1600), "hurt");
        assertFalse(Trip.looksOn(true, 15.9f, 12, 700, 1600), "near the health at which it leaves");
        assertFalse(Trip.looksOn(true, 20, 8, 149, 1600), "few rockets");
        assertFalse(Trip.looksOn(true, 20, 8, 700, 399), "elytras nearly worn out");
    }

    @Test void saysWhatIsMissing() {
        assertNull(Trip.missing(16, 0));
        assertNull(Trip.missing(10, 6));
        assertEquals("1 obsidian", Trip.missing(9, 6));
        assertEquals("6 other full blocks, or obsidian instead", Trip.missing(10, 0));
        assertEquals("6 obsidian and 6 other full blocks, or obsidian instead", Trip.missing(4, 0));
        assertEquals(3, Trip.again(64, 0));
        assertEquals(4, Trip.again(64, 64));
        assertEquals(0, Trip.again(30, 6));
        assertEquals(1, Trip.again(30, 32));
    }

    /** With nothing left for another portal: never back in from a bad exit, and home only through the portal that burns already. */
    @Test void neverLosesTheLastWayOut() {
        int waits = 0, homes = 0, gates = 0;
        for (int run = 0; run < 1000; run++) {
            Fake f = new Fake(new Random(run), 0, run % 3 * 0.1).turnsBack();
            f.narrow = 0.6;
            f.obsidian = 20 + run % 4 * 10;
            f.under = (x, z) -> Math.hypot(x - 100_000, z + 40_000) < 60_000;
            Do d = run(f, 0, 600_000);
            assertNotNull(d, "run " + run + " never ended: " + f.file + " " + f.doing);
            if (d.what() == What.STOP && f.obsidian < 10) {
                if (d.text().contains("too little to go back")) waits++;
                // Building failed there and cost some. Then it still went for the first one.
                else assertTrue(!f.nether || f.trip.saved().home, "run " + run + " " + d.text() + " " + f.file);
            }
            if (f.trip.saved().home && d.what() == What.FINISH) homes++;
            gates += f.gates;
        }
        System.out.println(waits + " wait beside a burning portal, " + homes + " went home, " + gates + " times into the tunnel there");
        assertTrue(waits > 300 && homes > 100 && gates > 50, waits + " " + homes + " " + gates);
    }

    /** A mark in the middle of a sea that the map doesn't know, and close to where it came in. The places it tries are far from each other, and then it goes back. */
    @Test void goesHomeWhenEveryExitIsBad() {
        for (int run = 0; run < 400; run++) {
            Fake f = new Fake(new Random(run), 0, run % 4 * 0.1).turnsBack();
            f.obsidian = run % 5 == 1 ? 40 : 90;
            f.under = (x, z) -> Math.hypot(x - 100_000, z + 40_000) < 60_000;
            Do d = run(f, run % 3 == 0 ? 1.0 / 3000 : 0, 600_000);
            assertNotNull(d, "run " + run + " never ended: " + f.file + " " + f.doing);
            if (d.text().contains("got stuck") || d.text().contains("couldn't get out") || d.text().contains("obsidian is missing")) continue;
            // It never goes in again without blocks for the way out.
            if (d.text().contains("too little to go back")) {
                assertTrue(f.obsidian < 10 && !f.nether, "run " + run + " " + d.text());
                continue;
            }
            assertEquals(What.FINISH, d.what(), "run " + run + " " + d.text() + " " + f.file);
            if (f.crossings < 2) continue; // it never got into the nether
            var s = f.trip.saved();
            assertTrue(s.home, "run " + run + " " + f.file);
            // Unless the server forgot one of them.
            if (run % 3 != 0) for (int i = 0; i < s.seas.size(); i++) for (int k = 0; k < i; k++) assertTrue(s.seas.get(i).away(s.seas.get(k).x(), s.seas.get(k).z()) > 100, "run " + run + " " + f.file);
        }
    }

    @Test void staysWhenItDoesNotHaveEnoughForThat() {
        Fake f = new Fake(new Random(1), 0, 0);
        f.obsidian = 90;
        f.under = (x, z) -> Math.hypot(x - 100_000, z + 40_000) < 60_000;
        f.trip.enough(far -> false);
        Do d = run(f, 0, 600_000);
        assertEquals(What.STOP, d.what());
        assertTrue(d.text().contains("doesn't have enough"), d.text());
        assertFalse(f.nether);
    }

    // ---- further out ----

    /** Every portal there fails, so it stands on the ground when nothing is left. It says so there, and doesn't take off once more. */
    @Test void endsOnTheGroundWhenNoPortalWorks() {
        Trip t = looking(Leg.LAST);
        t.saved().failed = 11;
        Do d = null;
        int built = 0;
        double x = 0, z = 0;
        for (int i = 0; i < 400 && (d == null || d.what() != What.STOP); i++) {
            boolean up = d != null && (d.what() == What.FLY || d.what() == What.LAND);
            if (up && d.what() == What.FLY) {
                x = d.x();
                z = d.z();
            }
            d = t.tick(seen(true, up && i % 3 != 0, x, z, Work.BUSY));
            if (d.what() != What.PORTAL) continue;
            built++;
            d = t.tick(seen(true, false, x, z, Work.FAILED));
        }
        assertEquals(What.STOP, d.what());
        assertEquals(9, built);
        assertTrue(t.saved().stands && d.text().contains("It stands in the nether"), d.text());
    }

    /** The goals it is sent to in the nether, without those that are the same one again. */
    private static List<Trip.Spot> goals(Fake f, double cuts, int longest, Do[] end) {
        var all = new ArrayList<Trip.Spot>();
        for (int t = 0; t < longest; t++) {
            if (f.r.nextDouble() < cuts) f.cut(null);
            end[0] = f.tick();
            if (end[0] != null) return all;
            var g = f.trip.goal();
            if (f.nether && f.trip.saved().settled == 3 && (all.isEmpty() || !all.getLast().equals(g))) all.add(g);
        }
        return fail("never ended: " + f.file);
    }

    /** No place at all to land and build, anywhere. It looks further and further out, never at the same place twice and never back at the start, and then it lands and logs out. */
    @Test void looksFurtherOutAndNeverTurnsBack() {
        for (int run = 0; run < 200; run++) {
            Fake f = new Fake(new Random(run), 0, 0);
            f.obsidian = 64;
            f.bare = 10_000;
            f.place = run % 4 != 3;
            var end = new Do[1];
            var goals = goals(f, run % 2 == 0 ? 0 : 1.0 / 2000, 400_000, end);
            var s = f.trip.saved();
            assertEquals(What.STOP, end[0].what(), "run " + run);
            assertTrue(f.nether && !s.home, "run " + run);
            assertEquals(f.place, s.stands, "run " + run + " " + end[0].text());
            assertTrue(end[0].text().contains(f.place ? "overworld blocks from the mark, and the trip is kept. Start it" : "no place to land in time"), end[0].text());
            assertFalse(end[0].text().contains("running low"), end[0].text());
            assertEquals(8, goals.size(), "run " + run + " " + goals);
            for (int i = 0; i < 8; i++) {
                double far = goals.get(i).away(12_500, -5000);
                assertTrue(Math.abs(far - 150 - i / 2 * 150) < 1 && goals.get(i).away(s.entered.x(), s.entered.z()) > 5000, "run " + run + " " + goals);
                for (int k = 0; k < i; k++) assertTrue(goals.get(i).away(goals.get(k).x(), goals.get(k).z()) >= 100, "run " + run + " " + goals);
            }
        }
    }

    /** Nowhere to build close to the mark, but there is further out. */
    @Test void comesOutFurtherOut() {
        int far = 0;
        for (int run = 0; run < 300; run++) {
            Fake f = new Fake(new Random(run), 0, 0);
            f.obsidian = 64;
            f.bare = 130 + run % 5 * 70;
            Do d = run(f, run % 2 == 0 ? 0 : 1.0 / 3000, 400_000);
            assertNotNull(d, "run " + run + " never ended: " + f.file);
            assertEquals(What.FINISH, d.what(), "run " + run + " " + d.text());
            var s = f.trip.saved();
            if (f.crossings < 2) continue;
            assertEquals(Leg.OUT, s.leg, "run " + run);
            assertFalse(s.home);
            if (s.settled == 3) far++;
        }
        assertTrue(far > 250, far + " further out");
    }

    /** Land that the map knows goes before unknown land that is a bit nearer, and sea that it knows is out. */
    @Test void ratherToLandThatItKnows() {
        Trip t = looking(Leg.LAST);
        t.saved().failed = 11;
        t.saved().goal = new Trip.Spot(10, 0);
        double x = t.saved().x, z = t.saved().z;
        t.coast((ox, oz) -> Math.hypot(ox - x, oz - z - 1800) < 150 ? Coast.Is.LAND : oz < z ? Coast.Is.SEA : Coast.Is.UNKNOWN);
        t.tick(seen(true, true, 0, 0, Work.BUSY));
        assertEquals(What.FLY, t.tick(seen(true, true, 0, 0, Work.FAILED)).what());
        assertTrue(t.goal().away(x / 8, z / 8 + 225) < 30, t.goal().toString());
        assertTrue(t.news().contains("looks further out"));
        for (int i = 0; i < 7; i++) {
            var g = t.goal();
            t.tick(seen(true, true, g.x(), g.z(), Work.BUSY));
            t.tick(seen(true, true, g.x(), g.z(), Work.FAILED));
            assertTrue(t.goal().z() > z / 8 - 1, "sea " + t.goal());
            assertNotEquals(g, t.goal());
        }
    }

    /** Only as far as its rockets and wings last, and not for ever. Then it lands at once, and with a restart in between, too. */
    @Test void stopsLookingWhenItWouldNotLast() {
        for (int kind = 0; kind < 3; kind++) {
            Trip t = looking(Leg.LAST);
            t.saved().failed = 11;
            t.saved().goal = new Trip.Spot(10, 0);
            if (kind == 0) t.enough(far -> far < 300);
            t.tick(seen(true, true, 0, 0, Work.BUSY));
            Do d = t.tick(seen(true, true, 0, 0, Work.FAILED));
            if (kind > 0) {
                assertEquals(What.FLY, d.what());
                t.saved().clock += 45 * 60 * 20 + 1;
                var s = GSON.fromJson(GSON.toJson(t.saved()), Trip.Saved.class);
                if (kind == 2) {
                    t = new Trip(s, () -> { });
                    t.tick(seen(true, true, 0, 0, Work.BUSY));
                }
                d = t.tick(seen(true, true, 0, 0, Work.BUSY));
            }
            assertEquals(What.SETTLE, d.what(), "kind " + kind);
            assertFalse(t.saved().home);
            for (int i = 0; i < 40; i++) d = t.tick(seen(true, false, 0, 0, Work.BUSY));
            assertEquals(What.STOP, d.what());
            // Whoever starts it lets it try all of them again.
            t.again();
            t.joined();
            d = t.tick(seen(true, false, 0, 0, Work.BUSY));
            for (int i = 0; i < 5 && d.what() == What.WAIT; i++) d = t.tick(seen(true, false, 0, 0, Work.BUSY));
            assertTrue(d.what() == What.FLY || d.what() == What.PORTAL, d.text());
            assertEquals(0, t.saved().settled);
        }
    }

    /** Every exit is bad, far from where it came in. Three near the mark and three further out, and it waits where it came out, not in the nether. */
    @Test void threeMoreExitsFurtherOut() {
        int all = 0;
        for (int run = 0; run < 200; run++) {
            Fake f = new Fake(new Random(run), 0, 0);
            f.obsidian = 140;
            f.under = (x, z) -> Math.hypot(x - 100_000, z + 40_000) < 60_000;
            Do d = run(f, run % 2 == 0 ? 0 : 1.0 / 3000, 600_000);
            assertNotNull(d, "run " + run + " never ended: " + f.file);
            var s = f.trip.saved();
            // After a login this world forgets what is around a portal, and the server can put it back to where it came in.
            if (run % 2 != 0) continue;
            assertFalse(s.home, "run " + run);
            assertTrue(s.entered.away(f.x / 8, f.z / 8) > 5000, "run " + run);
            assertEquals(What.STOP, d.what(), "run " + run + " " + d.text());
            assertTrue(d.text().contains("looked further out already") && !f.nether, "run " + run + " " + d.text());
            assertEquals(5, s.wrong.size());
            for (int i = 0; i < 5; i++) for (int k = 0; k < i; k++) assertTrue(s.wrong.get(i).away(s.wrong.get(k).x(), s.wrong.get(k).z()) > 100, "run " + run);
            all++;
        }
        assertEquals(100, all);
    }

    /** All the land around the mark was bad then. It doesn't look for a place to land there, also not when it is started in the air with as little. */
    @Test void landsAwayFromTheMarkWhenItWasBadThere() {
        Trip t = looking(Leg.LAST);
        double x = t.exit().x() / 8, z = t.exit().z() / 8;
        assertEquals(new Trip.Spot(x, z), t.onward(x + 200, z));
        t.saved().settled = 3;
        t.saved().outside.add(new Trip.Spot(x + 200, z));
        t.saved().low = "it found no place for the second portal, near the mark or further out";
        assertEquals(new Trip.Spot(x + 400, z), t.onward(x + 200, z));
        t.saved().stopped = "it found no place to land in time";
        t.again();
        Do d = t.tick(new Seen(true, true, true, x + 200, z, Work.BUSY, "", null, 40, false, "only 3 rockets left", false));
        assertEquals(What.SETTLE, d.what(), d.text());
        assertEquals(new Trip.Spot(x + 400, z), t.onward(x + 200, z));
        // With enough it begins near the mark again.
        t.saved().stopped = "it found no place to land in time";
        t.again();
        d = t.tick(new Seen(true, true, true, x + 200, z, Work.BUSY, "", null, 40, false, null, false));
        assertEquals(0, t.saved().settled, d.text());
        assertEquals(List.of(), t.saved().outside);
        assertNotEquals(What.SETTLE, d.what());
    }

    /** Back from a bad exit without blocks for another portal, far from the first one. It lands and logs out, and not inside the portal. */
    @Test void landsWithoutBlocksFarFromTheStart() {
        Trip t = looking(Leg.OUT);
        t.saved().entered = t.saved().nearest = new Trip.Spot(3000, 0);
        t.saved().back = true;
        t.blocks(4, 0);
        var in = new Seen(true, true, false, 0, 0, Work.BUSY, "", new Verdict(How.GOOD, new Cell(3, 65, 3), ""), 4, true, null, false);
        Do d = t.tick(in);
        assertEquals(What.STEP_OUT, d.what(), d.text());
        assertFalse(t.saved().home);
        d = t.tick(new Seen(true, true, true, 20, 0, Work.BUSY, "", null, 4, false, null, false));
        assertEquals(What.SETTLE, d.what(), d.text());
        for (int i = 0; i < 40; i++) d = t.tick(new Seen(true, true, false, 20, 0, Work.BUSY, "", in.verdict(), 4, false, null, false));
        assertEquals(What.STOP, d.what());
        assertTrue(d.text().contains("missing: 6 obsidian") && d.text().contains("too far from the first one"), d.text());
    }

    @Test void everythingThatCanGoWrong() {
        Map<String, Integer> ends = new TreeMap<>();
        int through = 0, crossings = 0;
        for (int run = 0; run < RUNS; run++) {
            Random r = new Random(run);
            Fake f = new Fake(r, run % 4 * 0.15, run % 3 * 0.1);
            Do d;
            try {
                d = run(f, run % 5 == 0 ? 0 : 1.0 / (300 << run % 5), 400_000);
            } catch (AssertionError e) {
                throw new AssertionError("run " + run + " " + f.file, e);
            }
            assertNotNull(d, "run " + run + " never ended: " + f.file + " " + f.doing);
            var s = f.trip.saved();
            if (d.what() == What.FINISH) {
                assertFalse(f.nether, "run " + run);
                if (s.leg == Leg.OUT) through++;
            }
            assertTrue(s.badExits < 3 && s.badArrivals <= 4, "run " + run);
            crossings += f.crossings;
            ends.merge(d.what() + " " + d.text(), 1, Integer::sum);
        }
        ends.forEach((k, v) -> System.out.println(v + " x " + k));
        System.out.println("trips: " + through + " of " + RUNS + " through, " + crossings + " times through a portal");
        assertTrue(through > RUNS / 2);
    }

    /** Cut once at every single moment of a trip, with and without the server going back in time. */
    @Test void cutAtEveryStep() {
        for (int seed = 0; seed < 3; seed++) for (int at = 0; at < 9000; at += 3) for (int back = 0; back < 2; back++) {
            Fake f = new Fake(new Random(seed), 0, 0), before = null;
            Do d = null;
            for (int t = 0; d == null; t++) {
                assertTrue(t < 60_000, "cut at " + at + ": " + f.file + " " + f.doing);
                if (t == at - 500 && back == 1) before = f.copy();
                if (t == at) f.cut(before);
                d = f.tick();
            }
            assertEquals(What.FINISH, d.what(), "cut at " + at + ": " + d.text());
            assertEquals(Leg.OUT, f.trip.saved().leg, "cut at " + at);
            assertTrue(Math.hypot(f.x - 100_000, f.z + 40_000) < 1500, "cut at " + at);
        }
    }

    /** Whatever made it leave is still there. */
    @Test void doesSomethingElseAfterAMonster() {
        assertEquals(What.ONWARD, afterAMonster(Leg.GOING, false, new Verdict(How.GOOD, new Cell(0, 64, 0), "")));
        assertEquals(What.PORTAL, afterAMonster(Leg.GOING, true, new Verdict(How.GOOD, new Cell(0, 64, 0), "")));
        assertEquals(What.FLY, afterAMonster(Leg.LAST, false, new Verdict(How.GOOD, new Cell(0, 64, 0), "")));
        assertEquals(What.PORTAL, afterAMonster(Leg.LAST, true, new Verdict(How.GOOD, new Cell(0, 64, 0), "")));
        assertEquals(What.BACK, afterAMonster(Leg.OUT, true, new Verdict(How.CAVE, new Cell(0, 64, 0), "it came out in a cave")));
        assertEquals(What.STEP_OUT, afterAMonster(Leg.IN, true, new Verdict(How.GOOD, new Cell(0, 64, 0), "")));
    }

    /** No time to look round then, and no logging out where the lava runs in as long as anything else is left. */
    @Test void hurriesWhenThePortalGoesOutInLava() {
        Cell up = new Cell(0, 65, 1);
        Verdict on = new Verdict(How.BAD, up, "lava", up, false, true), closed = new Verdict(How.BAD, null, "lava", null, false, true), low = new Verdict(How.BAD, up, "lava", null, false, true);
        assertEquals(What.STEP_OUT, inNether().tick(arrivedAt(on, Work.BUSY)).what());
        assertEquals(What.BACK, inNether().tick(arrivedAt(low, Work.BUSY)).what(), "up onto the block, which is dry");
        Trip t = inNether();
        var in = t.tick(arrivedAt(low, Work.BUSY));
        var up2 = t.tick(arrivedAt(low, Work.FAILED));
        assertEquals(What.BACK, up2.what());
        assertNotEquals(in, up2, "or it wouldn't start again");
        assertEquals(What.STOP, t.tick(arrivedAt(new Verdict(How.BAD, up, "lava"), Work.FAILED)).what(), "on the block");
        t = inNether();
        assertEquals(What.OPEN, t.tick(arrivedAt(closed, Work.BUSY)).what());
        assertEquals(What.WAIT, t.tick(arrivedAt(closed, Work.FAILED)).what());
        assertEquals(What.STEP_OUT, t.tick(arrivedAt(on, Work.BUSY)).what());
        t = inNether();
        What last = null;
        for (int i = 0; i < 1000 && last != What.STOP; i++) last = t.tick(arrivedAt(closed, i == 1 ? Work.FAILED : Work.BUSY)).what();
        assertEquals(What.STOP, last);
    }

    private static Trip inNether() {
        var saved = new Trip.Saved();
        saved.x = 80_000;
        saved.shortest = 100;
        saved.leg = Leg.IN;
        return new Trip(saved, () -> { });
    }

    private static Seen arrivedAt(Verdict v, Work work) { return new Seen(true, true, false, 0, 0, work, "it can't", v, 30, false, null, false); }

    private static What afterAMonster(Leg leg, boolean lit, Verdict v) {
        var saved = new Trip.Saved();
        saved.x = 80_000;
        saved.shortest = 100;
        saved.leg = leg;
        Trip t = new Trip(saved, () -> { });
        t.fled();
        boolean nether = leg == Leg.IN || leg == Leg.LAST;
        double x = nether ? 10_000 : 0;
        assertEquals(What.WAIT, t.tick(new Seen(nether, false, false, x, 0, Work.BUSY, null, v, 30, false, null, lit)).what());
        What first = t.tick(new Seen(nether, true, false, x, 0, Work.BUSY, null, v, 30, false, null, lit)).what();
        assertFalse(saved.fled);
        assertEquals(first, t.tick(new Seen(nether, true, false, x, 0, Work.BUSY, null, v, 30, false, null, false)).what(), "and stays with it");
        return first;
    }

    /** The flyer can't walk, so in a nook it only says so. */
    @Test void walksOutOfANookOnce() {
        String why = "There is no room to take off";
        Cell room = new Cell(6, 64, 0);
        for (var v : new Verdict[]{new Verdict(How.BAD, null, "no room", room), new Verdict(How.GOOD, room, "")}) {
            Trip t = nook();
            assertEquals(new Do(What.STEP_OUT, room, 0, 0, "Walking to where there is room to take off"), t.tick(inNook(Work.NEVER, why, v)));
            assertEquals(What.STEP_OUT, t.tick(inNook(Work.BUSY, null, v)).what());
            assertEquals(What.FLY, t.tick(inNook(Work.DONE, null, v)).what());
            assertEquals(What.STOP, t.tick(inNook(Work.NEVER, why, v)).what(), "it doesn't walk around for ever");
        }
        assertEquals(What.STOP, nook().tick(inNook(Work.NEVER, why, new Verdict(How.BAD, null, "no room"))).what());
        assertEquals(What.STOP, nook().tick(inNook(Work.NEVER, "No elytra left", new Verdict(How.GOOD, room, ""))).what());
    }

    private static Seen inNook(Work work, String why, Verdict v) { return new Seen(true, true, false, 5000, 0, work, why, v, 30, false, null, false); }

    private static Trip nook() {
        var saved = new Trip.Saved();
        saved.x = 80_000;
        saved.shortest = 100;
        saved.leg = Leg.FLY;
        Trip t = new Trip(saved, () -> { });
        assertEquals(What.FLY, t.tick(inNook(Work.BUSY, null, null)).what());
        return t;
    }

    /** Also across a restart, because every login may be one. */
    @Test void comesBackToOnePlaceOnlyAFewTimes() {
        Fake f = new Fake(new Random(3), 0, 0);
        for (int i = 0; i < 3; i++) {
            assertTrue(f.trip.leaves(10 * i, 0));
            f.load();
        }
        assertFalse(f.trip.leaves(30, 0));
        assertTrue(f.trip.leaves(30, 0), "someone started it again");
        for (int i = 1; i < 10; i++) assertTrue(f.trip.leaves(100 * i, 0), "it gets on in between");
    }

    /** In the air it circles, so another place some blocks away is no progress. */
    @Test void comesBackToTheAirOnlyAFewTimesWithoutGettingOn() {
        Fake f = new Fake(new Random(3), 0, 0);
        Trip.Spot to = f.trip.goal();
        for (int i = 0; i < 3; i++) {
            assertTrue(f.trip.leavesFlight(to.x() + 90, to.z() - 80 + 80 * i));
            f.load();
        }
        assertFalse(f.trip.leavesFlight(to.x() - 90, to.z()));
        assertTrue(f.trip.leavesFlight(to.x() - 90, to.z()), "someone started it again");
    }

    @Test void forgetsLeavingTheFlightWhenItGetsOn() {
        Fake f = new Fake(new Random(3), 0, 0);
        Trip.Spot to = f.trip.goal();
        for (int i = 20; i > 0; i--) {
            assertTrue(f.trip.leavesFlight(to.x() + 600 * i, to.z()), "after " + (20 - i));
            f.load();
        }
        // Back and forth is no way on.
        for (int i = 0; i < 2; i++) assertTrue(f.trip.leavesFlight(to.x() + (i % 2 == 0 ? 2000 : 600), to.z()));
        assertFalse(f.trip.leavesFlight(to.x() + 2000, to.z()));
    }

    /** An explosion puts a portal out, or it was on its way up already. */
    @Test void digsUpWhenThereIsNoPortalToGoBackInto() {
        var cave = new Verdict(How.CAVE, new Cell(0, 64, 0), "it came out in a cave");
        assertNotEquals(What.BACK, afterAMonster(Leg.OUT, false, cave));
        var saved = new Trip.Saved();
        saved.x = 80_000;
        saved.shortest = 100;
        saved.leg = Leg.OUT;
        Trip t = new Trip(saved, () -> { });
        t.fled();
        assertEquals(What.BACK, t.tick(new Seen(false, true, false, 0, 0, Work.BUSY, null, cave, 30, false, null, true)).what());
        assertEquals(What.DIG_UP, t.tick(new Seen(false, true, false, 0, 0, Work.FAILED, "the portal behind it is gone", cave, 30, false, null, false)).what());
        assertFalse(saved.back);
        assertNull(saved.stopped);
    }

    private static final Verdict CAVE = new Verdict(How.CAVE, new Cell(0, 64, 0), "it came out in a cave");
    private static Seen above(boolean air, Work work, String why) { return new Seen(false, true, air, 0, 0, work, why, air ? null : CAVE, 30, false, null, false); }
    private static Trip out(String ends) {
        var saved = new Trip.Saved();
        saved.x = 80_000;
        saved.shortest = 100;
        saved.leg = Leg.OUT;
        saved.ends = ends;
        return new Trip(saved, () -> { });
    }

    /** The first ticks after coming back look like being in the air, and a fall in a cave is one. */
    @Test void isOnlyThroughOnceItIsUp() {
        Trip t = out(null);
        for (int back = 0; back < 3; back++) {
            t.forget();
            for (int i = 0; i < 10; i++) assertEquals(What.ONWARD, t.tick(above(true, Work.BUSY, null)).what());
            What what = null;
            for (int i = 0; i < 100; i++) what = t.tick(above(false, Work.BUSY, null)).what();
            assertEquals(What.DIG_UP, what, "goes on digging, time " + back);
        }
        assertEquals(What.ONWARD, t.tick(above(false, Work.DONE, null)).what());
        What what = null;
        for (int i = 0; i < 60 && what != What.FINISH; i++) what = t.tick(above(true, Work.BUSY, null)).what();
        assertEquals(What.FINISH, what);
    }

    private static Seen below(boolean nether, boolean air, Work work) {
        var sea = new Verdict(How.CAVE, new Cell(0, 20, 0), "it came out in a cave under the sea", null, true);
        return new Seen(nether, true, air, 0, 0, work, work == Work.FAILED ? "something dangerous swims there" : null, air ? null : sea, 30, !nether, null, true);
    }
    private static What looksRound(Trip t) {
        What what = null;
        for (int i = 0; i < 400 && (what == null || what == What.WAIT); i++) what = t.tick(below(false, false, Work.BUSY)).what();
        return what;
    }

    /** With the setting off it goes back as always. */
    @Test void underTheSeaItOnlyGoesUpWhenItMay() {
        Trip t = out(null);
        assertEquals(What.BACK, looksRound(t));
        assertNull(t.saved().under);
        t = out(null);
        t.seas(true);
        assertEquals(What.SEA_UP, looksRound(t));
    }

    /** A disconnect somewhere on the way, also in the water, and it goes on there. */
    @Test void goesOnThroughTheSeaAfterALogin() {
        Trip t = out(null);
        t.seas(true);
        assertEquals(What.SEA_UP, looksRound(t));
        for (int back = 0; back < 5; back++) {
            t.forget();
            var at = new Seen(false, true, false, 30, 0, Work.BUSY, null, null, 30, false, null, false);
            for (int i = 0; i < 50; i++) assertEquals(What.SEA_UP, t.tick(at).what());
        }
        assertEquals(What.ONWARD, t.tick(new Seen(false, true, false, 30, 0, Work.DONE, null, null, 30, false, null, false)).what());
        What what = null;
        for (int i = 0; i < 60 && what != What.FINISH; i++) what = t.tick(below(false, true, Work.BUSY)).what();
        assertEquals(What.FINISH, what);
    }

    /** When it doesn't work, it is as if that had never been tried. */
    @Test void goesBackThroughThePortalWhenItCannotGetUpThroughTheSea() {
        Trip t = out(null);
        t.seas(true);
        assertEquals(What.SEA_UP, looksRound(t));
        What what = t.tick(below(false, false, Work.FAILED)).what();
        for (int i = 0; i < 400 && what == What.WAIT; i++) what = t.tick(below(false, false, Work.BUSY)).what();
        assertEquals(What.BACK, what);
        assertTrue(t.saved().noSea);
        assertNull(t.saved().under);
    }

    /** A creeper blew the portal up on its way back down. Below the sea there is nothing else then, and it doesn't try without end. */
    @Test void goesUpThroughTheSeaAgainWhenThePortalIsGone() {
        Trip t = out(null);
        t.seas(true);
        assertEquals(What.SEA_UP, looksRound(t));
        for (int time = 0; time < 2; time++) {
            What what = t.tick(below(false, false, Work.FAILED)).what();
            for (int i = 0; i < 400 && what == What.WAIT; i++) what = t.tick(below(false, false, Work.BUSY)).what();
            assertEquals(What.BACK, what, "time " + time);
            assertEquals(What.SEA_UP, t.tick(below(false, false, Work.FAILED)).what(), "time " + time);
            assertFalse(t.saved().back);
        }
        What what = t.tick(below(false, false, Work.FAILED)).what();
        for (int i = 0; i < 400 && what == What.WAIT; i++) what = t.tick(below(false, false, Work.BUSY)).what();
        assertEquals(What.BACK, what);
        assertNotEquals(What.SEA_UP, t.tick(below(false, false, Work.FAILED)).what());
        assertNotNull(t.saved().stopped);
    }

    @Test void digsAgainAfterALogOutWhenItCouldNotTakeOff() {
        Trip t = out("Through the nether");
        for (int back = 0; back < 3; back++) {
            t.forget();
            assertEquals(What.ONWARD, t.tick(above(false, Work.BUSY, null)).what());
            assertEquals(What.DIG_UP, t.tick(above(false, Work.FAILED, "something is above it")).what(), "time " + back);
            assertEquals(What.DIG_UP, t.tick(above(false, Work.BUSY, null)).what());
        }
        assertNotEquals(What.DIG_UP, t.tick(above(false, Work.FAILED, "there is no safe way up")).what());
        t.forget();
        t.tick(above(false, Work.BUSY, null));
        assertNotEquals(What.DIG_UP, t.tick(above(false, Work.FAILED, "something is above it")).what(), "it can't from there");
    }

    @Test void countsTheMonstersOfOnePlace() {
        Fake f = new Fake(new Random(3), 0, 0);
        f.trip.leaves(0, 0, true);
        f.trip.leaves(0, 0, false);
        assertFalse(f.trip.cornered(0, 0), "once was for something else");
        f.load();
        f.trip.leaves(10, 0, true);
        assertTrue(f.trip.cornered(0, 0));
        assertFalse(f.trip.cornered(100, 0), "another place");
        f.trip.leaves(100, 0, true);
        assertFalse(f.trip.cornered(100, 0));
    }

    /** It lands and stays out, a start without more of it changes nothing, and with more it goes on to the end. Also when it is cut off on the way. */
    @Test void landsWhenSomethingRunsOut() {
        for (int run = 0; run < 600; run++) {
            Fake f = new Fake(new Random(run), 0, 0);
            f.obsidian = 60;
            double cuts = run % 3 == 0 ? 1.0 / 500 : 0;
            while (!f.nether || !f.air) assertNull(f.tick());
            for (int t = run * 7 % 900; t > 0 && f.nether && f.air; t--) f.tick();
            if (!f.nether || !f.air) continue;
            f.place = run % 2 == 0;
            f.low = "only 24 rockets left";
            Do d = run(f, cuts, 200_000);
            assertNotNull(d, "run " + run + " " + f.file);
            assertEquals(What.STOP, d.what(), d.text());
            assertTrue(f.nether && d.text().contains("24 rockets") && d.text().contains(f.place ? "It stands in the nether" : "in the air"), d.text());
            assertEquals(f.air, !f.trip.saved().stands);
            f.cut(null);
            assertEquals(What.STOP, f.tick().what(), "it comes back by itself");
            // With nothing more in the bag.
            f.place = true;
            f.trip.again();
            f.cut(null);
            d = run(f, cuts, 20_000);
            assertEquals(What.STOP, d.what());
            assertFalse(f.air);
            f.trip.again();
            f.cut(null);
            d = run(f, 0, 20_000);
            assertTrue(d.what() == What.STOP && d.text().contains("still low"), d.text());
            f.low = null;
            f.trip.again();
            f.cut(null);
            d = run(f, cuts, 100_000);
            assertEquals(What.FINISH, d.what(), "run " + run + " " + d.text());
            assertEquals(Leg.OUT, f.trip.saved().leg);
        }
    }

    /** On the ground whatever took the totem is near, so it leaves at once. And only an order makes it look again. */
    @Test void leavesAtOnceOnTheGround() {
        Fake f = new Fake(new Random(4), 0, 0);
        f.trip.saved().leg = Leg.LAST;
        var few = new Seen(true, true, false, 12_500, -5000, Work.BUSY, null, null, 30, false, "a totem was used and only 1 is left", false);
        Do d = f.trip.tick(few);
        assertEquals(What.STOP, d.what());
        assertTrue(f.trip.saved().stands);
        var full = new Seen(true, true, false, 12_500, -5000, Work.BUSY, null, null, 30, false, null, false);
        assertEquals(What.STOP, f.trip.tick(full).what());
        f.trip.again();
        assertEquals(What.PORTAL, f.trip.tick(full).what());
    }

    /** In the overworld the usual flight looks after that. */
    @Test void onlyInTheNether() {
        Fake f = new Fake(new Random(5), 0, 0);
        assertEquals(What.PORTAL, f.trip.tick(new Seen(false, true, true, 0, 0, Work.BUSY, null, null, 30, false, "only 3 rockets left", false)).what());
        assertNull(f.trip.saved().low);
    }

    @Test void startsAgainAfterItStopped() {
        Fake f = new Fake(new Random(2), 0, 1);
        f.nether = true;
        f.trip.saved().leg = Leg.LAST;
        f.x = 12_500;
        f.z = -5000;
        Do d = run(f, 0, 100_000);
        assertEquals(What.STOP, d.what());
        assertEquals(What.STOP, f.tick().what(), "stays stopped");
        f.cut(null);
        assertEquals(What.STOP, f.tick().what(), "also after a restart");
        f.trip.again();
        assertNotEquals(What.STOP, f.trip.tick(new Seen(true, true, true, f.x, f.z, Work.BUSY, null, null, 30, false, null, false)).what());
    }
}
