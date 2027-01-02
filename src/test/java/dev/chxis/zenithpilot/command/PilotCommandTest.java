package dev.chxis.zenithpilot.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.zenith.command.api.CommandContext;
import com.zenith.command.api.CommandSource;
import com.zenith.discord.Embed;
import dev.chxis.zenithpilot.core.Moment;
import dev.chxis.zenithpilot.core.Course;
import dev.chxis.zenithpilot.core.Finds;
import dev.chxis.zenithpilot.core.Leads;
import dev.chxis.zenithpilot.core.Pilot;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.Tasks;
import dev.chxis.zenithpilot.core.WorldMap;
import dev.chxis.zenithpilot.task.Diary;
import dev.chxis.zenithpilot.task.Disk;
import dev.chxis.zenithpilot.task.FlightTasks;
import dev.chxis.zenithpilot.task.Link;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class PilotCommandTest {
    @TempDir Path folder;
    private final List<Throwable> problems = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final Disk disk = new Disk((text, e) -> problems.add(e));
    private final List<String> asked = new ArrayList<>();
    private final CommandDispatcher<CommandContext> dispatcher = new CommandDispatcher<>();
    private FlightTasks tasks;
    private Course course;
    private boolean pictures = true, saves = true, records = true;
    private List<Moment> moments = List.of();
    private List<dev.chxis.zenithpilot.core.Item> items = List.of();

    private final Pilot pilot = new Pilot() {
        @Override public void follow(Course c) { course = c; }
        @Override public Course course() { return course; }
        @Override public void pause(boolean paused) { asked.add("pause " + paused); }
        @Override public boolean paused() { return false; }
        @Override public void flyAbove(int y) { asked.add("height " + y); }
        @Override public List<dev.chxis.zenithpilot.core.Item> items() { return items; }
        @Override public boolean savesElytra() { return saves; }
        @Override public Tasks.Answer saveElytra(boolean on) { return new Tasks.Answer(true, "saves " + (saves = on)); }
        @Override public Tasks.Answer airPortals(boolean on) { return new Tasks.Answer(false, "air " + on); }
        @Override public Tasks.Answer rememberNether(boolean on) { return new Tasks.Answer(false, "remember " + on); }
        @Override public List<Moment> moments() { return moments; }
        @Override public boolean recordsMoments() { return records; }
        @Override public Tasks.Answer recordMoments(boolean on) { return new Tasks.Answer(true, "records " + (records = on)); }
        @Override public PilotState state() {
            return new PilotState("Some_One", true, false, 0, false, true, false, "overworld", 800, 210, -1600, 0, 31, 18, 20, 6, 390, 640, 1, "Climbing", "");
        }
    };
    private Diary diary;
    private final WorldMap map = new WorldMap() {
        @Override public Age age(String dimension, int x, int z) { return Age.UNKNOWN; }
        @Override public byte[] picture(String dimension, int x, int z, int across, int pixels) {
            asked.add("map " + x + " " + z + " " + across);
            return pictures ? new byte[]{1} : null;
        }
    };

    private List<Leads.Lead> suggested = List.of();
    private final Leads leads = new Leads() {
        @Override public List<Lead> best(String dimension, double x, double z, int most) {
            asked.add("best " + dimension + " " + (int) x + " " + (int) z + " " + most);
            return suggested;
        }
        @Override public boolean ready() { return true; }
        @Override public Tasks.Answer hide(String id) { return null; }
        @Override public Tasks.Answer showHidden() { return null; }
        @Override public int hidden() { return 0; }
    };

    private int from = 40;

    @BeforeEach void register() throws IOException {
        Link link = new Link() {
            @Override public void logOut() { asked.add("out"); }
            @Override public void logIn() { asked.add("in"); }
            @Override public boolean chunkLoaded(int x, int z) { return true; }
        };
        tasks = new FlightTasks(folder, pilot, map, link, (ping, tone, title, text, d, x, z) -> { }, f -> { }, disk);
        Finds finds = () -> List.of(new Finds.Find(0, "minecraft:overworld", 1, 2, 3, "Stash", "", false, 55), new Finds.Find(9, "minecraft:the_nether", 4, 5, 6, "Big base", "", true));
        diary = new Diary(folder, disk, finds, java.time.ZoneOffset.UTC, d -> { });
        dispatcher.register(new PilotCommand(tasks, finds, leads, pilot, map, diary).register());
    }

    @AfterEach void written() {
        disk.awaitDone();
        problems.forEach(Throwable::printStackTrace);
        assertEquals(List.of(), problems);
    }

    private record Source(boolean owner) implements CommandSource {
        @Override public String name() { return "Test"; }
        @Override public boolean validateAccountOwner(CommandContext c) { return owner; }
        @Override public void logEmbed(CommandContext c, Embed e) { }
    }

    private Embed run(String command) throws CommandSyntaxException {
        CommandContext c = CommandContext.create(command, new Source(true));
        dispatcher.execute(command, c);
        return c.getEmbed();
    }

    private void does(String command, String... words) throws CommandSyntaxException {
        String text = run(command).description();
        for (String w : words) assertTrue(text.contains(w), command + ": " + text);
    }

    @Test void searchedLandCanBeLeftOutOrNot() throws CommandSyntaxException {
        for (String command : List.of("spiral", "spiral 14", "spiral 1000 200", "spiral 1000 200 9", "lanes", "lanes 9", "lanes here 9 400 west", "lanes here 9 400", "lanes 100 200", "lanes 100 200 9", "lanes 100 200 9 400 east",
            "box 0 0 3200 1600", "box 0 0 3200 1600 20", "goto 1000 -2000 spiral", "goto 1000 -2000 lanes", "goto 1000 -2000 overworld spiral")) {
            run("pilot " + command + " all");
            assertFalse(tasks.job().lines().skips(), command + " all");
            run("pilot " + command + " skip");
            assertTrue(tasks.job().lines().skips(), command + " skip");
            run("pilot " + command);
            assertTrue(tasks.job().lines().skips(), command);
        }
        does("pilot estimate 0 0 3200 1600 20 all", "About ");
        does("pilot estimate 0 0 3200 1600 skip", "About ");
        does("pilot skip now off", "searches all of its land");
        assertFalse(tasks.job().lines().skips());
        does("pilot skip now on", "leaves out land");
        does("pilot skip off", "search all of their land");
        run("pilot spiral");
        assertFalse(tasks.job().lines().skips());
        run("pilot spiral skip");
        assertTrue(tasks.job().lines().skips());
        does("pilot skip on", "leave out land");
        does("pilot skip months 24", "for 24 months");
        does("pilot skip months 0", "for always");
    }

    @Test void everythingCanBeTyped() throws CommandSyntaxException {
        does("pilot goto 1000 -2000", "X 1000, Z -2000", "a spiral");
        does("pilot goto 1000 -2000 lanes", "lanes with gap");
        does("pilot goto 1000 -2000 circle", "circling");
        does("pilot goto 1000 -2000 overworld", "a spiral");
        does("pilot goto 1000 -2000 overworld straight", "straight on");
        does("pilot goto 1000 -2000", "Through the overworld, about", "takes the nether from 15,000 blocks on");
        does("pilot nether from 20000", "from 20,000 blocks on");
        does("pilot goto 1000 -2000", "from 20,000 blocks on");
        does("pilot goto 1000 -2000.5 straight", "straight on");
        does("pilot spiral", "Spiral from here");
        does("pilot spiral 14", "from here", "gap 14");
        does("pilot spiral 1000 200", "around X 1000, Z 200");
        does("pilot spiral 1000 200 9", "around X 1000, Z 200", "gap 9");
        does("pilot spiral 10 20", "around X 10, Z 20");
        does("pilot gap 12", "gap is 12");
        does("pilot gap auto", "gap is");
        does("pilot lanes", "from here");
        does("pilot lanes 9", "from here", "gap 9");
        does("pilot lanes here 9 400 west", "from here", "400 chunks long", "gap 9");
        does("pilot lanes 100 200 9 400", "X 100, Z 200", "400 chunks long");
        does("pilot box 0 0 3200 1600", "201 x 101 chunks");
        does("pilot box 0 0 3200 1600 20", "gap 20");
        does("pilot estimate 0 0 3200 1600 20", "About ");
        does("pilot trail", "trail");
        does("pilot today", "Nothing is counted yet");
        does("pilot summary 7", "every day at 07:00");
        assertTrue(run("pilot today").title().contains("Since"));
        does("pilot summary off", "No more daily summary");
        does("pilot nether 80800 -1600", "80,000 blocks", "Rockets: needs 390, has 0", "Obsidian: needs 30", "only counts");
        does("pilot goto 80800 -1600 nether", "can't fly in the nether");
        does("pilot goto 80800 -1600 nether circle", "can't fly in the nether");
        does("pilot totems 3", "at least 3 are left", "needs 4");
        does("pilot totems always", "after every totem");
        does("pilot nether stop", "isn't on a trip");
        does("pilot trail 8000 -160 90", "Flying to the trail at X 8000, Z -160");
        does("pilot height 240", "above Y 240");
        does("pilot pause", "Paused");
        does("pilot resume", "Going on");
        does("pilot land", "can't land");
        does("pilot portal", "can't land");
        does("pilot portal through", "can't land");
        does("pilot ground off", "doesn't land");
        does("pilot circle off", "flies on past");
        does("pilot circle on", "once around each find");
        does("pilot swap off", "saves false");
        does("pilot swap on", "saves true");
        does("pilot airplace off", "air false");
        does("pilot airplace on", "air true");
        does("pilot remember on", "remember true");
        does("pilot remember off", "remember false");
        does("pilot updates 30", "every 30 min");
        does("pilot updates 0", "No more");
        does("pilot logout", "stays out");
        does("pilot start", "online");
        does("pilot finds", "Big base**, 1 Jan", "in the nether", "Stash**, score 55, 1 Jan");
        tasks.discordFrom(() -> from, score -> from = score);
        does("pilot finds discord 60", "a score of 60 or more");
        assertEquals(60, tasks.discordFrom());
        does("pilot finds discord 0", "every find");
        assertThrows(CommandSyntaxException.class, () -> run("pilot finds discord 101"));
        assertTrue(run("pilot import").description().startsWith("There is no import-pattern.json"));
        assertTrue(asked.containsAll(List.of("height 240", "out")));
    }

    @Test void goesOnWithWhatWasReplaced() throws CommandSyntaxException {
        does("pilot saved", "Nothing is kept");
        does("pilot continue", "Nothing is kept");
        does("pilot lanes here 9 400 south", "from here");
        for (int i = 0; i < 200; i++) course.yaw(800, -1600 + i * 20, 30);
        does("pilot goto 1000 -2000 circle", "circling", "is kept, so you can go on with it: pilot continue");
        does("pilot saved", "**1.** Lanes, lane 1, gap 9", "Goes on at X 800, Z 2380 in the overworld", "3,980 blocks away, about 2 min", "Kept ", "`.pilot continue 1` goes on");
        does("pilot continue 2", "There is only one.");
        does("pilot continue 1", "Going on with this: Lanes, lane 1, gap 9", "X 800, Z 2380 (3,980 blocks");
        does("pilot saved", "Nothing is kept");
        does("pilot goto 0 0 circle", "is kept");
        for (String c : List.of("pilot continue nether", "pilot continue 1 nether")) assertTrue(run(c).description().contains("Nothing was changed"), c);
        does("pilot continue", "Going on with this");
        does("pilot spiral", "is kept");
        does("pilot continue", "Going on with this: Lanes");
    }

    @Test void savedSplits() throws Exception {
        does("pilot splits", "No split is saved");
        does("pilot splits follow 1", "no saved split with number 1");
        // One that was left on the way to another.
        does("pilot trail 8000 -160 90", "Flying to the trail");
        does("pilot trail 100 200 -45", "Flying to the trail");
        does("pilot splits", "**1.** A trail it left here, going west\nX 8000, Z -160 in the overworld", "7,343 blocks away, about 4 min", "Left ", "`.pilot splits follow 1`");
        does("pilot splits follow 1", "Flying to split 1 at X 8000, Z -160 (7,343 blocks");
        does("pilot splits", "**1.**", "It is on the way there", "**2.** A trail it left here, going southeast");
        does("pilot splits follow 1", "on the way to that one already");
    }

    @Test void listsTheBadMoments() throws CommandSyntaxException {
        does("pilot moments", "None is recorded.");
        does("pilot moments off", "records false");
        does("pilot moments", "Recording is turned off.");
        does("pilot moments on", "records true");
        var all = new java.util.ArrayList<Moment>();
        for (int i = 0; i < 200; i++) all.add(new Moment(1_800_000_000_000L - i * 60_000L, Moment.Kind.DISCONNECTED, "Lost the connection: number " + i + " *_" + "x".repeat(250), "Climbing", i + ".gz"));
        moments = all;
        does("pilot moments", "number 0 \\*\\_x", "At that time: Climbing.", "number 9 ", "The last 10 of 200.");
        assertFalse(run("pilot moments").description().contains("number 10 "));
        assertTrue(run("pilot moments").description().length() < 4096);
    }

    @Test void saysWhatItTakes() throws CommandSyntaxException {
        items = List.of(new dev.chxis.zenithpilot.core.Item(6, "elytra", 1, 432, 432), new dev.chxis.zenithpilot.core.Item(7, "netherite_chestplate", 1, 9, 9), new dev.chxis.zenithpilot.core.Item(12, "firework_rocket", 64, 0, 0));
        does("pilot goto 108800 -1600", "a spiral", "about 25 of its 103 elytra durability", "After that its elytras last about 3 hours");
        does("pilot goto 9000000 -1600", "Careful: that probably won't last");
        assertFalse(run("pilot goto 108800 -1600 nether").description().contains("Usually"), "only when it goes");
        does("pilot nether 80800 -1600", "Usually about 11 min", "counts with 36 min");
        run("pilot swap off");
        does("pilot goto 108800 -1600", "Saving the elytra is turned off", "about 1,080 of its 103 elytra durability", "Careful: that probably won't last");
    }

    @Test void suggestions() throws CommandSyntaxException {
        does("pilot suggest", "Nothing worth searching");
        suggested = List.of(new Leads.Lead("a", Leads.Kind.TRAIL, "overworld", 8000, -160, 90, true, 12345, "It goes on."),
                new Leads.Lead("b", Leads.Kind.PATCH, "overworld", 1, 2, Float.NaN, false, Double.NaN, "It is wide."));
        does("pilot suggest", "**Trail goes on here**, good", "X 8000, Z -160 in the overworld", "12,345 blocks away", "It goes on.", "**Someone was busy here**, maybe", "It is wide.");
        assertEquals(List.of("best overworld 800 -1600 5", "best overworld 800 -1600 5"), asked);
    }

    @Test void wrongOnesChangeNothing() {
        for (String c : List.of("pilot spiral 1000", "pilot goto 5", "pilot gap 0", "pilot goto 1 2 dance", "pilot box 1 2 3", "pilot lanes 9 400 50 0", "pilot goto 1 2 nether dance", "pilot goto 1 2 overworld dance", "pilot nether from", "pilot nether from far", "pilot goto nether", "pilot totems 0", "pilot totems never", "pilot swap", "pilot swap maybe", "pilot circle", "pilot splits follow", "pilot splits follow x", "pilot splits follow 0", "pilot airplace")) {
            assertThrows(CommandSyntaxException.class, () -> run(c), c);
        }
        assertNull(course);
    }

    @Test void statusHasWhatMattersAndAMap() throws CommandSyntaxException {
        for (String c : List.of("pilot", "pilot status")) {
            Embed e = run(c);
            assertEquals("Some\\_One: Online", e.title());
            List<String> names = e.fields().stream().map(Embed.Field::name).toList();
            assertTrue(names.containsAll(List.of("Position", "Now", "Task", "Speed", "Good elytras", "Rockets", "Health")), names.toString());
            assertTrue(e.fields().getFirst().value().startsWith("X 800, Y 210, Z -1600 in the overworld\nNether: X 100, Z -200"));
            assertEquals("attachment://map.png", e.image());
        }
        pictures = false;
        assertNull(run("pilot").image());
        assertEquals("Nothing is on the map there yet.", run("pilot map 5 6").description());
    }

    @Test void mapsOfAnyPlace() throws CommandSyntaxException {
        run("pilot map");
        run("pilot map 2000");
        run("pilot map -50 60");
        run("pilot map -50 60 900");
        assertEquals(List.of("map 800 -1600 4096", "map 800 -1600 2000", "map -50 60 4096", "map -50 60 900"), asked);
    }

    @Test void onlyTheOwner() {
        CommandContext c = CommandContext.create("pilot status", new Source(false));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("pilot status", c));
        assertEquals("Not Authorized!", c.getEmbed().title());
        assertTrue(c.getEmbed().fields().isEmpty());
    }

    @Test void discordTroubleStaysThere() throws Exception {
        CompletableFuture<String> second = new CompletableFuture<>();
        List<String> problems = new ArrayList<>();
        DiscordNews news = new DiscordNews(pilot, map, (ping, e) -> {
            if (e.title().contains("Stash")) throw new IllegalStateException("off");
            second.complete(ping + " " + e.title());
        }, (text, e) -> problems.add(text));
        news.find(new Finds.Find(0, "minecraft:overworld", 1, 2, 3, "Stash", "", false));
        news.find(new Finds.Find(0, "minecraft:overworld", 1, 2, 3, "Big base", "", true));
        assertEquals("true Some\\_One: Big base found", second.get(5, TimeUnit.SECONDS));
        assertEquals(1, problems.size());
    }
}
