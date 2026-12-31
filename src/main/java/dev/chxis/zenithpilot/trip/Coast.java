package dev.chxis.zenithpilot.trip;

/**
 * Where a portal comes out on land, as far as the bot's own map knows it. Water is no floor for the server, so under the sea
 * it nearly always takes a cave, however high the portal in the nether is.
 */
@FunctionalInterface
public interface Coast {
    enum Is { UNKNOWN, LAND, SEA }

    Coast NOTHING = (x, z) -> Is.UNKNOWN;

    /** For a portal that leads to these overworld blocks. */
    Is at(double x, double z);
}
