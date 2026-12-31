package dev.chxis.zenithpilot.ground;

/** How much health a fire will still take. The game only tells that it burns, and not for how long, so this counts with the longest. */
public final class Fire {
    /** Ticks it burns after lava, and after anything else, and those in which it takes one health. */
    private static final int LAVA = 300, OTHER = 160, EACH = 20;
    /** The news that it burns comes a moment after the lava. */
    private static final int NEWS = 20;

    private int left, out;

    /** Once per tick. @param inFire whether it stands in one, which starts it again */
    public void tick(boolean inLava, boolean inFire, boolean burning) {
        out = burning || inLava ? 0 : out + 1;
        if (left > 0) left--;
        if (inLava) left = LAVA;
        else if (inFire || burning && left == 0) left = Math.max(left, OTHER);
        else if (out > NEWS) left = 0;
    }

    /** Health it takes until it is out. */
    public float takes() { return (float) left / EACH; }
}
