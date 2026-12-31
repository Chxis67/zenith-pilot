package dev.chxis.zenithpilot.ground;

/** What a totem that went off in the nether means: go on while there are enough, or leave once it is out of the danger. */
public final class Totems {
    /** For the limit: leaves after every one. */
    public static final int ALWAYS = -1;
    public static final int USUAL = 2;
    /** The server tells what is left a moment after it goes off, and the next one has to get into the hand. */
    private static final long SETTLE = 600, SOON = 120_000, SHAKEN = 45_000;

    /** @param out why it leaves, or null when it goes on */
    public record Decision(int left, String out) { }

    private long last = Long.MIN_VALUE / 2, settles;
    private boolean pending, twice, stranger, few;
    private String out;

    /** How many it should have at the start, so that the first one that goes off doesn't end the trip. */
    public static int needed(int limit) { return limit == ALWAYS ? USUAL : Math.max(limit, 1) + 1; }

    /** @param near whether a stranger is */
    public void pop(long now, boolean near) {
        twice |= now - last < SOON;
        stranger |= near;
        last = now;
        settles = now + SETTLE;
        pending = true;
    }

    /** @return what it means, once for each time, or null */
    public Decision tick(long now, int left, int limit) {
        if (!pending || now < settles) return null;
        pending = false;
        few = false;
        if (stranger) out = "a totem was used with a stranger near";
        else if (twice) out = "two totems were used within two minutes";
        else if (limit == ALWAYS) out = "a totem was used";
        else if (few = left < limit) out = "a totem was used and only " + left + (left == 1 ? " is" : " are") + " left";
        return new Decision(left, out);
    }

    /** Whether it only has too few left, and nothing else is wrong. */
    public boolean few() { return few && out != null; }
    /** Why it has to leave as soon as that is safe, or null. */
    public String out() { return out; }
    /** Shortly after one went off its health is low, and that alone is no reason to leave. */
    public boolean shaken(long now) { return now - last < SHAKEN && out == null; }

    /** It has left. */
    public void reset() {
        pending = twice = stranger = few = false;
        out = null;
    }
}
