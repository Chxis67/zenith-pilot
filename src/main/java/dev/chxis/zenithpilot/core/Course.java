package dev.chxis.zenithpilot.core;

/** Says where to fly. The pilot asks once a tick, on the bot's thread. */
public interface Course {
    /** The direction in degrees (Minecraft yaw), or NaN to keep the direction it has. */
    float yaw(double x, double z, double blocksPerSecond);
    /** One short line for people, such as "Spiral, lane 12, gap 20". */
    String describe();
    /** Called every few seconds and when flying stops, so progress survives a restart. */
    default void save() {}
}
