package dev.chxis.zenithpilot.core;

/**
 * Something bad that happened and was recorded. There is never a place or the name of a player in it.
 * @param time  in milliseconds since 1970
 * @param doing what it was trying to do right before that
 * @param file  the name of the recording
 */
public record Moment(long time, Kind kind, String text, String doing, String file) {
    /** The least bad first. */
    public enum Kind { DAMAGE, GLIDE, FAILED, TOTEM, LOGGED_OUT, DISCONNECTED, DIED }

    public String words() { return text + (doing.isEmpty() ? "." : ". At that time: " + doing + "."); }
}
