package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.FlightSession;

import java.util.Locale;

public final class Times {
    private Times() { }

    /** Rounded, because it is only an estimate. */
    public static String text(double seconds) {
        if (seconds >= 48 * 3600) return String.format(Locale.ROOT, "%,d days", Math.round(seconds / 86_400));
        return FlightSession.duration(seconds < 60 ? Math.round(Math.max(0, seconds)) : 60 * Math.round(seconds / 60));
    }
}
