package dev.chxis.zenithpilot.command;

import com.zenith.discord.DiscordBot;
import com.zenith.discord.Embed;
import dev.chxis.zenithpilot.core.Finds.Find;
import dev.chxis.zenithpilot.core.Pilot;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.WorldMap;
import dev.chxis.zenithpilot.task.Diary;
import dev.chxis.zenithpilot.task.News;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static com.zenith.Globals.DISCORD;

/** Sends messages with Zenith's own Discord bot, from a thread of its own. With Discord off they only reach the terminal. */
public final class DiscordNews implements News {
    /** Sends to Zenith's channel. */
    interface Sender { void send(boolean ping, Embed embed); }

    private static final int WIDE = 4096, CLOSE = 768, DAY = 16_384;

    /** A long time without Discord must not fill the memory, so the oldest messages give way. */
    private final ThreadPoolExecutor thread = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(100), r -> {
        Thread t = new Thread(r, "Zenith Pilot messages");
        t.setDaemon(true);
        return t;
    }, new ThreadPoolExecutor.DiscardOldestPolicy());
    private final Pilot pilot;
    private final WorldMap map;
    private final Sender sender;
    private final BiConsumer<String, Throwable> problem;

    public DiscordNews(Pilot pilot, WorldMap map, BiConsumer<String, Throwable> problem) {
        this(pilot, map, (ping, embed) -> DISCORD.sendEmbedMessage(ping ? DiscordBot.mentionAccountOwner() : null, embed), problem);
    }

    DiscordNews(Pilot pilot, WorldMap map, Sender sender, BiConsumer<String, Throwable> problem) {
        this.pilot = pilot;
        this.map = map;
        this.sender = sender;
        this.problem = problem;
    }

    @Override public void tell(boolean ping, Tone tone, String title, String text, String dimension, double x, double z) {
        send(ping, tone, title, e -> {
            e.description(text);
            Look.picture(e, map, dimension, x, z, WIDE);
        });
    }

    public void find(Find f) {
        send(f.big(), Tone.GOOD, f.title() + " found", e -> {
            e.description("**" + Look.place(f.dimension(), f.x(), f.y(), f.z()) + "**\n" + f.why());
            Look.picture(e, map, f.dimension(), f.x(), f.z(), CLOSE);
        });
    }

    /** @param seen what it saw on the round */
    public void wentAround(Find f, String seen) {
        send(false, Tone.INFO, f.title() + ", a closer look", e -> {
            e.description("**" + Look.place(f.dimension(), f.x(), f.y(), f.z()) + "**\n" + seen);
            Look.picture(e, map, f.dimension(), f.x(), f.z(), CLOSE);
        });
    }

    public void status(PilotState s, String task) {
        send(false, Tone.INFO, "Status", e -> {
            Look.status(e, s, task);
            Look.picture(e, map, s.dimension(), s.x(), s.z(), WIDE);
        });
    }

    public void day(Diary.Day d, int finds) {
        send(false, Tone.INFO, "The last day", e -> {
            PilotState s = pilot.state();
            Look.day(e, d, finds, s);
            if (s != null && s.online() && !s.inQueue()) Look.picture(e, map, s.dimension(), s.x(), s.z(), DAY);
        });
    }

    private void send(boolean ping, Tone tone, String title, Consumer<Embed> fill) {
        thread.execute(() -> {
            try {
                PilotState s = pilot.state();
                Embed e = Look.embed(s == null ? null : s.account(), title, tone);
                fill.accept(e);
                sender.send(ping, e);
            } catch (Throwable e) {
                problem.accept("Could not send a Discord message", e);
            }
        });
    }
}
