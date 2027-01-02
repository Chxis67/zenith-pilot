package dev.chxis.zenithpilot.moment;

import java.util.List;

/**
 * How things are in one tick, as the bot sees it. This has the real position, so it only stays in memory, and what goes into
 * a file is made by {@link Recording}.
 *
 * @param world   the dimension, such as overworld
 * @param off     degrees it still has to turn to the right for its course, or null when it has none
 * @param stands  on the ground, and not only what Zenith says after a teleport
 * @param lands   on its way down on purpose
 * @param waits   ticks it has stood still in the air for the world to load
 * @param rounds  how often the glide was started, and backs how often the server moved it back, since the plugin started
 * @param known   whether the server has told its health here
 * @param hurts   how often the server said that something hurt it, and by what it was the last time, such as "from a ghast"
 * @param wears   ids of head, chest, legs, feet, offhand and hand, 0 for nothing
 * @param leg     the part of a trip through the nether, or null
 */
public record Tick(long time, String world, double x, double y, double z, double vx, double vy, double vz, float yaw, float pitch, Float off,
                   boolean stands, boolean gliding, boolean plate, boolean lands, int waits, int rounds, int backs,
                   boolean known, float health, float extra, int food, int hurts, String by,
                   int durability, List<Integer> wears, int rockets, int totems, int elytras,
                   String leg, String doing, double tps, List<Near> monsters, Cube around) {

    /** One that could hurt it, from where it is itself. @param yaw the direction to it, like the one it looks in, and up in blocks */
    public record Near(String kind, double blocks, double yaw, double up, boolean angry) { }

    /** The blocks close around it, as the game's numbers: {@link #SIDE} each way and {@link #HIGH} up, first along x, then z, then y. -1 isn't loaded. Only some ticks have it. */
    public record Cube(int x, int y, int z, short[] states) {
        public static final int SIDE = 7, HIGH = 8, BELOW = 3;
    }

    String doingAll() { return (leg == null ? "" : "Nether trip, " + leg + ". ") + doing; }
}
