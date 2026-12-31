package dev.chxis.zenithpilot.ground;

/**
 * When something hits it in the air of the nether and stays within reach. In a narrow place it flies round in circles there, and
 * then every second costs another hit. With the elytra on that is 8 health from a piglin. It can't fight in the air, so it leaves.
 */
public final class Mauled {
    /** Blocks from which they still get to it. */
    public static final double REACH = 6;
    /** It has to have so much health left after one more hit. */
    public static final float WELL = 8;
    /** Ticks: whoever is quick is out of reach by then, and nobody may take longer. A hit counts for so long. */
    private static final int QUICK = 5, LONGEST = 20, COUNTS = 60;
    private static final float HIT = 1.5f;

    private float last = -1, lost;
    private int since = COUNTS, beside;

    /**
     * Once per tick in the air, with the health that the server has told.
     * @param near whether one of them is within reach
     */
    public boolean tick(float health, boolean near) {
        float takes = last - health;
        last = health;
        // The first hit counts from when it came. Until it is out of there each one only makes it worse.
        if (near && takes >= HIT) {
            if (since >= COUNTS) since = 0;
            lost = takes;
        } else if (since < COUNTS) since++;
        // With so little it doesn't wait for the next one, only for as long as it takes to fly past.
        beside = near && health < WELL ? beside + 1 : 0;
        if (beside > QUICK) return true;
        if (!near || since >= COUNTS) return false;
        return health < WELL || health - lost < WELL && since >= QUICK || since >= LONGEST;
    }

    public void reset() {
        last = -1;
        since = COUNTS;
        beside = 0;
    }
}
