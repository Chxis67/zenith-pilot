package dev.chxis.zenithpilot.moment;

import dev.chxis.zenithpilot.core.Moment.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TapeTest {
    private final Tape tape = new Tape();
    private final Ticks t = new Ticks();

    private static List<Kind> kinds(Tape.Stretch s) { return s.events().stream().map(Tape.Event::kind).toList(); }

    @Test void nothingIsKeptOfAGoodFlight() {
        assertNull(t.run(tape, 5000));
        assertNull(tape.leave());
    }

    @Test void hasTheTimeBeforeAndAfter() {
        t.run(tape, 2000);
        t.doing = "Climbing";
        t.run(tape, 1);
        tape.happened(Kind.TOTEM, "A totem went off", t.time);
        t.doing = "Something else";
        assertNull(t.run(tape, Tape.AFTER - 1));
        var s = t.run(tape, 1);
        assertEquals(Tape.KEEP + Tape.AFTER, s.ticks().size());
        assertEquals("Climbing", s.events().getFirst().doing());
        assertEquals(0, s.skipped());
    }

    @Test void aLostConnectionIsWrittenAtOnce() {
        t.run(tape, 100);
        tape.happened(Kind.DISCONNECTED, "Lost the connection: Timed out", t.time);
        assertEquals(100, tape.leave().ticks().size());
        assertNull(tape.leave());
        tape.happened(Kind.DISCONNECTED, "Lost the connection: Timed out", t.time);
        assertNull(tape.leave(), "it wasn't in the world");
    }

    @Test void onlyLosingMoreThanALittleCounts() {
        t.run(tape, 50);
        t.health = 17;
        assertNull(t.run(tape, 300));
        t.health = 20;
        t.run(tape, 10);
        t.hurts++;
        t.by = "from a ghast";
        t.health = 13;
        var s = t.run(tape, Tape.AFTER + 1);
        assertEquals(List.of(Kind.DAMAGE), kinds(s));
        assertEquals("Lost 7 health from a ghast", s.events().getFirst().text());
    }

    @Test void manySmallHitsAreMuchToo() {
        t.run(tape, 50);
        for (int i = 0; i < 4; i++) {
            t.health -= 1;
            assertNull(t.run(tape, 10));
        }
        assertNotNull(t.run(tape, Tape.AFTER));
    }

    @Test void goldenHeartsThatRunOutAreNoDamage() {
        t.extra = 16;
        t.run(tape, 50);
        t.extra = 0;
        assertNull(t.run(tape, 300));
        t.extra = 16;
        t.run(tape, 50);
        t.hurts++;
        t.run(tape, 2);
        t.extra = 6;
        assertEquals(List.of(Kind.DAMAGE), kinds(t.run(tape, Tape.AFTER + 1)));
    }

    @Test void dying() {
        t.run(tape, 50);
        t.health = 0;
        t.by = "by lava";
        var s = t.run(tape, Tape.AFTER + 1);
        assertEquals(List.of(Kind.DIED), kinds(s));
        assertEquals("It died by lava", s.events().getFirst().text());
    }

    @Test void theServerMayEndTheGlideForAMoment() {
        for (int i = 0; i < 100; i++) {
            t.gliding = true;
            assertNull(t.run(tape, 6));
            t.gliding = false;
            assertNull(t.run(tape, Tape.GONE - 1));
        }
    }

    @Test void aGlideThatStaysGone() {
        t.run(tape, 100);
        t.doing = "Falling";
        t.gliding = false;
        var s = t.run(tape, 300);
        assertEquals(List.of(Kind.GLIDE), kinds(s));
        assertEquals("The glide ended in the air", s.events().getFirst().text());
        assertEquals("Gliding down", s.events().getFirst().doing());
    }

    @Test void landingOnPurposeIsNoLostGlide() {
        t.run(tape, 100);
        t.lands = true;
        t.run(tape, 50);
        t.gliding = false;
        t.stands = true;
        t.run(tape, 2);
        t.lands = false;
        assertNull(t.run(tape, 300));
    }

    @Test void waitingForLandOrAnotherWorldIsNoLostGlide() {
        t.run(tape, 100);
        t.gliding = false;
        t.waits = 1;
        assertNull(t.run(tape, 300));
        t.gliding = true;
        t.waits = 0;
        t.run(tape, 100);
        t.world = "the_nether";
        t.gliding = false;
        t.health = 5;
        assertNull(t.run(tape, 300));
    }

    @Test void whatBelongsTogetherIsOneMoment() {
        t.run(tape, 100);
        t.health = 8;
        t.run(tape, 20);
        tape.happened(Kind.TOTEM, "A totem went off", t.time);
        t.run(tape, 20);
        tape.happened(Kind.LOGGED_OUT, "Logged out: a totem was used", t.time);
        t.run(tape, 2);
        assertEquals(List.of(Kind.DAMAGE, Kind.TOTEM, Kind.LOGGED_OUT), kinds(tape.leave()));
    }

    @Test void oneThatGoesOnAndOnEnds() {
        t.run(tape, 100);
        int ticks = 0;
        for (Tape.Stretch s = null; s == null; ticks++) {
            tape.happened(ticks % 2 == 0 ? Kind.TOTEM : Kind.FAILED, "Again " + ticks, t.time);
            s = tape.tick(t.next());
            assertTrue(ticks <= Tape.LONGEST);
            if (s != null) assertEquals(2, s.events().size());
        }
        assertEquals(Tape.LONGEST, ticks);
    }

    @Test void theSameThingIsNotRecordedAgainAndAgain() {
        t.run(tape, 100);
        int files = 0;
        for (int i = 0; i < 60 * 60 * 20; i++) {
            if (i % 200 == 0) tape.happened(Kind.FAILED, "It didn't land, " + i + " blocks up", t.time);
            if (tape.tick(t.next()) != null) files++;
        }
        assertEquals(Often.SAME, files);
        t.run(tape, 200);
        tape.happened(Kind.FAILED, "It didn't land, 7 blocks up", t.time);
        var s = t.run(tape, Tape.AFTER);
        assertTrue(s.skipped() > 100, "it says how many there were: " + s.skipped());
    }

    @Test void allTogetherHaveALimitButWhatIsWorseStillComes() {
        t.run(tape, 100);
        int files = 0;
        for (int i = 0; i < 40; i++) {
            tape.happened(Kind.FAILED, "Another reason " + (char) ('a' + i), t.time);
            if (t.run(tape, 700) != null) files++;
        }
        assertEquals(Often.ALL, files);
        tape.happened(Kind.DISCONNECTED, "Lost the connection: Timed out", t.time);
        assertNotNull(tape.leave());
    }

    @Test void rightAfterARecordingOnlySomethingWorseCounts() {
        t.run(tape, 100);
        tape.happened(Kind.TOTEM, "A totem went off", t.time);
        assertNotNull(t.run(tape, Tape.AFTER));
        tape.happened(Kind.FAILED, "It didn't land", t.time);
        assertNull(t.run(tape, 200));
        tape.happened(Kind.LOGGED_OUT, "Logged out: because of that", t.time);
        assertNotNull(tape.leave());
    }
}
