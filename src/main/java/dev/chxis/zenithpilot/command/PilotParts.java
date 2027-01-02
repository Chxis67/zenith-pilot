package dev.chxis.zenithpilot.command;

import com.zenith.command.api.Command;
import com.zenith.module.api.Module;
import dev.chxis.zenithpilot.Config;
import dev.chxis.zenithpilot.core.Finds;
import dev.chxis.zenithpilot.core.Leads;
import dev.chxis.zenithpilot.core.Pilot;
import dev.chxis.zenithpilot.core.WorldMap;
import dev.chxis.zenithpilot.find.FindLog;
import dev.chxis.zenithpilot.find.StashFinder;
import dev.chxis.zenithpilot.task.Diary;
import dev.chxis.zenithpilot.task.Disk;
import dev.chxis.zenithpilot.task.FlightTasks;
import dev.chxis.zenithpilot.task.ZenithLink;
import dev.chxis.zenithpilot.world.Portals;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;

import static com.zenith.Globals.BLOCK_DATA;

/**
 * Puts tasks, finding, messages and the command together for the plugin class: register {@link #module} and
 * {@link #command}, and then call {@link #begin}.
 */
public final class PilotParts {
    private final Disk disk;
    private final DiscordNews news;
    private final FindLog finds;
    private final FlightTasks tasks;
    private final StashFinder finder;
    private final Diary diary;
    private final Portals portals;
    private final PilotModule module;
    private final PilotCommand command;

    /** @param folder this account's own */
    public PilotParts(Path folder, Pilot pilot, WorldMap map, Leads leads, Logger log) throws IOException {
        this(folder, pilot, map, leads, new Disk(log::error), log);
    }

    private PilotParts(Path folder, Pilot pilot, WorldMap map, Leads leads, Disk disk, Logger log) throws IOException {
        this.disk = disk;
        news = new DiscordNews(pilot, map, log::warn);
        finds = new FindLog(folder, disk);
        tasks = new FlightTasks(folder, pilot, map, new ZenithLink(), news, finds::add, finds.all(), disk);
        finder = new StashFinder(folder, BLOCK_DATA.blockStateRegistrySize(), BLOCK_DATA::getBlockDataFromBlockStateId, finds, (f, look) -> {
            if (f.isSure(tasks.discordFrom())) news.find(f);
            if (look) tasks.found(f);
        }, log::info, disk);
        diary = new Diary(folder, disk, finds, ZoneId.systemDefault(), d -> news.day(d, finds(d)));
        portals = new Portals(folder, disk, log::warn);
        module = new PilotModule(pilot, tasks, finder, news, diary);
        command = new PilotCommand(tasks, finds, leads, pilot, map, diary);
    }

    /** @param save keeps the settings on disk */
    public void finds(Config.Finds config, Runnable save) {
        tasks.discordFrom(() -> config.discordFrom, score -> {
            config.discordFrom = score;
            save.run();
        });
        tasks.rounds(() -> config.circle, on -> {
            config.circle = on;
            save.run();
        }, (f, whole) -> finder.wentAround(f, whole, (now, seen) -> {
            if (now.isSure(tasks.discordFrom())) news.wentAround(now, seen);
        }));
    }

    private int finds(Diary.Day d) { return diary.found(d, System.currentTimeMillis()); }

    public FlightTasks tasks() { return tasks; }
    public Diary diary() { return diary; }
    public Finds finds() { return finds; }
    public Portals portals() { return portals; }
    public Module module() { return module; }
    public Command command() { return command; }

    /** Goes on with the saved task. The last things are written when Java stops. */
    public void begin() {
        tasks.begin();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            tasks.save();
            finder.flush();
            diary.save();
            disk.awaitDone();
        }, "Zenith Pilot shutdown"));
    }
}
