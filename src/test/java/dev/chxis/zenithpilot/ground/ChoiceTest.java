package dev.chxis.zenithpilot.ground;

import dev.chxis.zenithpilot.ground.Choice.Mob;
import dev.chxis.zenithpilot.ground.Choice.Near;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChoiceTest {
    private static final Cell HERE = new Cell(0, 70, 0);
    private static final Choice.Sight OPEN = (m, c) -> true, WALL = (m, c) -> false;

    private static Near at(Mob what, double away) { return new Near(what, 0.5 + away, 70, 0.5); }
    private static boolean good(Mob what, double away, Choice.Sight sight) { return Choice.may(HERE, List.of(at(what, away)), sight, false); }

    @Test void keepsAwayFromMonsters() {
        for (Mob m : Mob.values()) for (var sight : new Choice.Sight[]{OPEN, WALL}) assertFalse(good(m, 23, sight), m + " waits there");
        assertTrue(good(Mob.OTHER, 25, OPEN));
        assertFalse(good(Mob.ANGRY, 63, WALL), "it comes through walls");
        assertTrue(good(Mob.ANGRY, 65, OPEN));
        assertFalse(good(Mob.GHAST, 79, OPEN), "it may come nearer while the portal is built");
        assertTrue(good(Mob.GHAST, 81, OPEN));
        assertTrue(good(Mob.GHAST, 30, WALL));
        assertFalse(good(Mob.BLAZE, 47, OPEN));
        assertTrue(good(Mob.BLAZE, 49, OPEN));
        assertTrue(good(Mob.BLAZE, 30, WALL));
        assertFalse(good(Mob.WITHER, 99, WALL), "it digs through");
        assertTrue(good(Mob.WITHER, 101, OPEN));
        assertTrue(Choice.may(HERE, List.of(), OPEN, false));
    }

    @Test void takesTheLeastBadOneOnlyWhenItIsLate() {
        Cell far = new Cell(40, 70, 0), near = new Cell(10, 70, 0), free = new Cell(300, 70, 0);
        var ghast = List.of(new Near(Mob.GHAST, 0, 75, 0));
        assertEquals(List.of(), Choice.of(List.of(near, far), ghast, OPEN, false));
        assertEquals(List.of(far), Choice.of(List.of(near, far), ghast, OPEN, true));
        assertEquals(List.of(free), Choice.of(List.of(near, far, free), ghast, OPEN, true), "a good one is still better");
        var two = List.of(new Near(Mob.OTHER, 40, 70, 5), new Near(Mob.OTHER, 45, 70, 0), new Near(Mob.OTHER, 10, 70, 20));
        assertEquals(List.of(near), Choice.of(List.of(far, near), two, OPEN, true), "one is better than two");
    }

    @Test void neverBesideAWither() {
        Cell far = new Cell(95, 70, 0);
        var wither = List.of(new Near(Mob.WITHER, 0, 75, 0));
        assertEquals(List.of(), Choice.of(List.of(HERE, far), wither, WALL, true));
        assertFalse(Choice.may(far, wither, WALL, true));
    }
}
