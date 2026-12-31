package dev.chxis.zenithpilot.fly;

import dev.chxis.zenithpilot.ground.Care.Do;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EatTest {
    @Test void dropsACarrotForWhatSavesIt() {
        assertTrue(Eat.makesWay(Do.FOOD, 30, Do.ENCHANTED));
        assertTrue(Eat.makesWay(Do.FOOD, 1, Do.FIRE_POTION));
        assertTrue(Eat.makesWay(Do.APPLE, 5, Do.ENCHANTED));
        assertFalse(Eat.makesWay(Do.APPLE, 25, Do.ENCHANTED), "that one is almost eaten");
        assertFalse(Eat.makesWay(Do.ENCHANTED, 5, Do.FIRE_POTION));
        assertFalse(Eat.makesWay(Do.FOOD, 5, Do.APPLE));
        assertFalse(Eat.makesWay(Do.FOOD, 5, Do.NOTHING));
    }
}
