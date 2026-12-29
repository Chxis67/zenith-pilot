package dev.chxis.stashfinder.guard;

import java.util.List;

/** The elytra decision, kept free of game classes so it can be tested. */
public final class GuardLogic {
    /** Below this an elytra counts as empty. Gliding stops at 1, so this leaves a little room for lag. */
    static final int EMPTY = 3;

    public enum WhenAllLow { LOG_OUT, USE_UP_THEN_LOG_OUT, ONLY_WARN }
    public enum Action { NOTHING, SWAP, LOG_OUT, WARN }

    /** @param slot inventory menu slot, ignored for the worn one */
    public record Elytra(int slot, int remaining, int max) {
        boolean low(double limitPercent) { return remaining <= EMPTY || remaining * 100.0 / max <= limitPercent; }
    }
    public record Decision(Action action, int slot) { }

    private static final Decision NOTHING = new Decision(Action.NOTHING, -1);

    private GuardLogic() { }

    public static Decision decide(Elytra worn, List<Elytra> spares, double limitPercent, WhenAllLow mode) {
        if (!worn.low(limitPercent)) return NOTHING;
        Elytra good = null;
        Elytra fullest = null;
        for (Elytra e : spares) {
            if (fullest == null || e.remaining > fullest.remaining) fullest = e;
            if (!e.low(limitPercent) && (good == null || e.remaining > good.remaining)) good = e;
        }
        if (good != null) return new Decision(Action.SWAP, good.slot);
        return switch (mode) {
            case LOG_OUT -> new Decision(Action.LOG_OUT, -1);
            case ONLY_WARN -> new Decision(Action.WARN, -1);
            case USE_UP_THEN_LOG_OUT -> {
                if (worn.remaining > EMPTY) yield new Decision(Action.WARN, -1);
                if (fullest != null && fullest.remaining > EMPTY) yield new Decision(Action.SWAP, fullest.slot);
                yield new Decision(Action.LOG_OUT, -1);
            }
        };
    }
}
