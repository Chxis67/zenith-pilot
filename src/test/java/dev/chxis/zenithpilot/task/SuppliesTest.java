package dev.chxis.zenithpilot.task;

import dev.chxis.zenithpilot.core.PilotState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SuppliesTest {
    private final Supplies supplies = new Supplies();

    private List<String> run(int seconds, int elytras, int rockets, int totems, boolean player) {
        List<String> told = new ArrayList<>();
        var s = new PilotState("Some_One", true, false, 0, player, true, false, "minecraft:overworld", 0, 400, 0, 0, 30, 20, 20, elytras, 300, rockets, totems, "", "");
        for (int i = 0; i < seconds; i++) {
            String text = supplies.tick(s);
            if (text != null) told.add(text);
        }
        return told;
    }

    @Test void tellsOnceUntilThereIsMoreAgain() {
        assertEquals(List.of(), run(300, 4, 180, 2, false));
        assertEquals(List.of("2 good elytras left, with the one it wears"), run(300, 2, 180, 2, false));
        assertEquals(List.of(), run(300, 1, 180, 2, false));
        run(1, 5, 180, 2, false);
        assertEquals(List.of("1 good elytra left, with the one it wears\n20 rockets left\nNo totem left"), run(300, 1, 20, 0, false));
    }

    @Test void notRightAfterJoiningOrWhileSomeonePlays() {
        assertEquals(List.of(), run(30, 0, 0, 0, false));
        assertEquals(List.of(), run(300, 4, 180, 2, false));
        assertEquals(List.of(), run(300, 0, 0, 0, true));
    }
}
