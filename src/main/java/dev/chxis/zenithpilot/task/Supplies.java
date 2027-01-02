package dev.chxis.zenithpilot.task;

import dev.chxis.zenithpilot.core.PilotState;

import java.util.ArrayList;
import java.util.List;

/** Tells before the account runs out of something, once each time it gets low. */
public final class Supplies {
    /** The elytra it wears counts too. */
    private static final int ELYTRAS = 2, ROCKETS = 32;
    /** The inventory comes a while after joining, and items can be on the way from one place to another. */
    private static final int SECONDS = 60;

    private static final class Watch {
        private int low;
        private boolean told;

        /** @return whether to tell about it now */
        boolean check(boolean isLow) {
            if (!isLow) {
                low = 0;
                told = false;
                return false;
            }
            if (told || ++low < SECONDS) return false;
            return told = true;
        }
    }

    private final Watch elytras = new Watch(), rockets = new Watch(), totems = new Watch();

    /** Too few elytras or rockets to fly more than it has to. */
    static boolean isLow(PilotState s) { return s.goodElytras() <= ELYTRAS || s.rockets() <= ROCKETS; }

    /** Once a second while the account is in the world. @return what to tell, or null */
    public String tick(PilotState s) {
        if (s.playerInControl()) return null;
        List<String> all = new ArrayList<>();
        // Every one is asked, so that each of them counts.
        if (elytras.check(s.goodElytras() <= ELYTRAS)) all.add(s.goodElytras() + (s.goodElytras() == 1 ? " good elytra" : " good elytras") + " left, with the one it wears");
        if (rockets.check(s.rockets() <= ROCKETS)) all.add(s.rockets() + " rockets left");
        if (totems.check(s.totems() == 0)) all.add("No totem left");
        return all.isEmpty() ? null : String.join("\n", all);
    }
}
