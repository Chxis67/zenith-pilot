package dev.chxis.zenithpilot.command;

import com.zenith.discord.Embed;
import com.zenith.util.Color;
import dev.chxis.stashfinder.core.Portal;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.WorldMap;
import dev.chxis.zenithpilot.task.Diary;
import dev.chxis.zenithpilot.task.News;
import dev.chxis.zenithpilot.task.Times;

import java.util.List;
import java.util.Locale;

/** How answers and messages look. */
final class Look {
    private static final int ROSE = 0xF43F5E, GREEN = 0x22C55E, AMBER = 0xF59E0B, RED = 0xB91C1C;
    private static final int PIXELS = 768;

    private Look() { }

    static Embed embed(String account, String title, News.Tone tone) {
        return Embed.builder().title(escape(account) + ": " + title).color(color(tone));
    }

    static Color color(News.Tone tone) {
        return Color.fromInt(switch (tone) {
            case INFO -> ROSE;
            case GOOD -> GREEN;
            case WARNING -> AMBER;
            case PROBLEM -> RED;
        });
    }

    static String escape(String s) { return s == null || s.isEmpty() ? "The account" : s.replace("_", "\\_"); }

    /** @param task what it was told to do and how that goes */
    static Embed status(Embed e, PilotState s, String task) {
        if (s == null || !s.online()) return e.addField("Now", s != null && s.warning() != null && !s.warning().isEmpty() ? s.warning() : "Offline").addField("Task", task);
        if (s.inQueue()) return e.addField("Now", "In the queue, place " + s.queuePosition()).addField("Task", task);
        String doing = s.playerInControl() ? "Someone is playing on it" : s.doing() == null || s.doing().isEmpty() ? s.gliding() ? "Flying" : "Not flying" : s.doing();
        e.addField("Position", place(s.dimension(), s.x(), s.y(), s.z()));
        if (!task.contains(doing)) e.addField("Now", doing);
        e.addField("Task", task)
                .addField("Speed", String.format(Locale.ROOT, "%.0f blocks/s", s.blocksPerSecond()), true)
                .addField("Good elytras", s.goodElytras() + (s.elytraDurability() > 0 ? " (" + s.elytraDurability() + " left on this one)" : ""), true)
                .addField("Rockets", s.rockets(), true)
                .addField("Health", String.format(Locale.ROOT, "%.0f of 20", s.health()), true)
                .addField("Food", s.food() + " of 20", true)
                .addField("Totems", s.totems(), true);
        if (s.warning() != null && !s.warning().isEmpty()) e.addField("Warning", s.warning());
        return e;
    }

    static Embed day(Embed e, Diary.Day d, int finds, PilotState s) {
        e.addField("Flown", String.format(Locale.ROOT, "%,.0f blocks", d.blocks()), true)
                .addField("In the world", Times.text(d.seconds()), true)
                .addField("Stashes and bases", finds, true)
                .addField("Durability lost", d.wear() + (d.elytras() > 0 ? ", " + d.elytras() + (d.elytras() == 1 ? " elytra" : " elytras") + " used up" : ""), true)
                .addField("Rockets used", d.rockets(), true)
                .addField("Left the server", d.left() + (d.left() == 1 ? " time" : " times"), true)
                .addField("Lowest health", String.format(Locale.ROOT, "%.0f of 20", d.lowestHealth()), true);
        Diary.lasts(d, s).ifPresent(left -> e.addField("Elytras last", "about " + Times.text(left) + " more like this", true));
        return e;
    }

    /** The closest of eight directions. */
    static String compass(float yaw) { return List.of("south", "southwest", "west", "northwest", "north", "northeast", "east", "southeast").get(Math.floorMod(Math.round(yaw / 45), 8)); }

    static String place(String dimension, double x, double y, double z) {
        String id = dimension == null ? "" : dimension.substring(dimension.indexOf(':') + 1);
        String other = Portal.otherSide("minecraft:" + id, x, z);
        return "X " + (long) Math.floor(x) + ", Y " + (long) Math.floor(y) + ", Z " + (long) Math.floor(z)
                + " in the " + id.replaceFirst("^the_", "").replace('_', ' ') + (other == null ? "" : "\n" + other);
    }

    /** Adds a map when there is one. The rest of the message matters more. */
    static boolean picture(Embed e, WorldMap map, String dimension, double x, double z, int across) {
        if (dimension == null || !Double.isFinite(x) || !Double.isFinite(z)) return false;
        try {
            byte[] png = map.picture(dimension, (int) Math.floor(x), (int) Math.floor(z), across, PIXELS);
            if (png == null) return false;
            e.fileAttachment(new Embed.FileAttachment("map.png", png)).image("attachment://map.png");
            return true;
        } catch (RuntimeException | LinkageError problem) {
            return false;
        }
    }
}
