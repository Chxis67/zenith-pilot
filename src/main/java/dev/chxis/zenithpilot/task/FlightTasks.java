package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.AtomicFile;
import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.flight.Box;
import dev.chxis.stashfinder.flight.PatternFile;
import dev.chxis.stashfinder.follow.TrailBrain;
import dev.chxis.zenithpilot.core.Choice;
import dev.chxis.zenithpilot.core.Finds.Find;
import dev.chxis.zenithpilot.core.Followed;
import dev.chxis.zenithpilot.core.Item;
import dev.chxis.zenithpilot.core.Job;
import dev.chxis.zenithpilot.core.NetherTrip;
import dev.chxis.zenithpilot.core.Pilot;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.Tasks;
import dev.chxis.zenithpilot.core.Way;
import dev.chxis.zenithpilot.core.WorldMap;
import dev.chxis.zenithpilot.task.News.Tone;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Turns what people ask for into courses for one account, and keeps it all on disk.
 *
 * <p>Commands and {@link #tick} take this object's lock. The bot's thread never does: it only calls the course, so it
 * can't end up waiting for a command.
 */
public final class FlightTasks implements Tasks {
    private static final int MAX_GAP = 256;
    private static final double WORLD = 29_999_000;
    /** Blocks per second with Pitch40, before we know better. */
    private static final double USUAL_PACE = 30;
    /** Only used before anything better is known. */
    private static final int GUESSED_GAP = 7;
    /** Chunks seen twice between lanes. */
    private static final int OVERLAP = 2;
    private static final int LANE = 625;
    /** Further away than this from everything known about it, a saved trail is not worth flying back to. */
    private static final double TRAIL_RESUME = 20_000;
    private static final int STATUS_MINUTES = 60;
    /** The inventory comes a while after joining. */
    private static final int LOW_SECONDS = 60, EMPTY_BAG = 20;
    private static final String IMPORT = "import-pattern.json";
    /** How long land counts as searched, and what it can be set to. */
    private static final int MONTHS = 12, MOST_MONTHS = 120;
    /** Seconds between two looks at all that is left, and milliseconds that an answer waits for the map. */
    private static final int LOOK = 20, READING = 3000;
    /** Blocks a saved spot may be from its line. It can lie off it while turning into it. */
    private static final double OFF_LINE = 1000;

    private final Path folder, file;
    private final Pilot pilot;
    private final WorldMap map;
    private final Link link;
    private final News news;
    private final Consumer<Find> notes;
    private final Disk disk;
    private final KeptPatterns kept;
    private final Splits splits;
    private final FollowedTrails trails;
    /** About the pattern that the last new task replaced, for its answer. */
    private String replaced = "";

    private volatile Flight flight;
    /** Flown instead of the flight for a short while, or null. */
    private volatile Round round;
    private final Rounds rounds;
    private volatile BooleanSupplier circles = () -> false;
    private volatile Consumer<Boolean> setCircles = on -> { };
    private volatile IntSupplier discordFrom = () -> 0;
    private volatile IntConsumer setDiscordFrom = score -> { };
    private volatile BiConsumer<Find, Boolean> wentAround = (find, whole) -> { };
    /** Seconds that the supplies have been low. */
    private int lowFor;
    /** Where the flight belongs. */
    private volatile String dimension;
    private volatile TrailBrain.Memory lastTrail;
    private volatile String trailDimension;
    private volatile boolean paused, loggedOut;
    /** When to log in again by itself, or 0. */
    private volatile long backAt;
    /** When it was told to fly this, or 0. */
    private volatile long since;
    private volatile Integer height;
    /** Leave trails that go back and forth when a better one is known. */
    private volatile boolean leaveZigzags;
    private volatile int side, statusMinutes;
    /** New patterns also search what is searched already. */
    private volatile boolean searchAll;
    private volatile int searchedMonths;
    private int looks;
    private volatile double pace;

    /** The last dimension the account really was in. */
    private String current = "minecraft:overworld";
    private boolean toldWaiting;
    /** Whether someone knows that it probably won't last, and for how many seconds it has looked like that. */
    private volatile boolean warned;
    private int low;
    private volatile int netherFrom;
    /** Shorter trips through the nether are refused anyway. */
    private volatile IntSupplier shortestTrip = () -> 0;
    private final Deque<Integer> sides = new ArrayDeque<>();

    /**
     * @param folder this account's own
     * @param notes  gets what is worth keeping about trails
     */
    public FlightTasks(Path folder, Pilot pilot, WorldMap map, Link link, News news, Consumer<Find> notes, Disk disk) throws IOException {
        this(folder, pilot, map, link, news, notes, List.of(), disk);
    }

    /** @param noted what was noted before, which says when a split was seen */
    public FlightTasks(Path folder, Pilot pilot, WorldMap map, Link link, News news, Consumer<Find> notes, List<Find> noted, Disk disk) throws IOException {
        this.folder = folder;
        this.file = folder.resolve("task.json");
        this.pilot = pilot;
        this.map = map;
        this.link = link;
        this.news = news;
        this.notes = notes;
        this.disk = disk;
        SavedTask saved = SavedTask.load(file);
        paused = saved.paused;
        loggedOut = saved.loggedOut;
        backAt = saved.backAt;
        since = saved.since;
        height = saved.height;
        leaveZigzags = saved.leaveZigzags;
        warned = saved.warned;
        netherFrom = saved.netherFrom == null ? Choice.USUAL : saved.netherFrom;
        side = saved.side;
        pace = saved.pace > 0 ? saved.pace : USUAL_PACE;
        statusMinutes = saved.statusMinutes == null ? STATUS_MINUTES : Math.max(0, saved.statusMinutes);
        searchAll = saved.searchAll != null && saved.searchAll;
        searchedMonths = saved.searchedMonths == null ? MONTHS : Math.clamp(saved.searchedMonths, 0, MOST_MONTHS);
        lastTrail = saved.memory;
        trailDimension = saved.trailDimension;
        dimension = saved.dimension;
        if (dimension != null) current = dimension;
        if (saved.legs != null) {
            PatternFlight p = new PatternFlight(saved.legs, saved.spot, saved.arriving, () -> pace);
            if (saved.done) p.goOn();
            flight = p;
        } else if (saved.target != null) flight = new PointFlight(saved.target, saved.circle, saved.arrived, saved.yaw);
        else if (saved.trail) flight = trail(saved.memory, saved.yaw);
        if (flight != null) flight.onSave(this::save);
        kept = new KeptPatterns(folder.resolve("kept-patterns.json"), disk, now());
        splits = new Splits(folder, disk, noted, lastTrail, trailDimension, flight instanceof TrailFlight);
        trails = new FollowedTrails(folder, disk, noted, lastTrail, trailDimension, flight instanceof TrailFlight);
        rounds = new Rounds(folder, disk);
        if (saved.round != null && saved.round.valid() && dimension != null) {
            round = new Round(saved.round, flight);
            round.onSave(this::save);
        }
    }

    /**
     * Flies once around each find.
     * @param on    the switch, and set changes it
     * @param after gets the find, and whether it was all the way around
     */
    public void rounds(BooleanSupplier on, Consumer<Boolean> set, BiConsumer<Find, Boolean> after) {
        circles = on;
        setCircles = set;
        wentAround = after;
    }

    /** Something to look at from all sides. On any thread. */
    public void found(Find f) { if (circles.getAsBoolean()) rounds.found(f); }

    @Override public boolean circlesFinds() { return circles.getAsBoolean(); }

    @Override public Answer circleFinds(boolean on) {
        setCircles.accept(on);
        return yes(on ? "It flies once around each find, and then goes on where it was. Not around what is probably natural." : "It flies on past what it finds.");
    }

    /** @param from the lowest score that Discord hears about, and set changes it */
    public void discordFrom(IntSupplier from, IntConsumer set) {
        discordFrom = from;
        setDiscordFrom = set;
    }

    @Override public int discordFrom() { return discordFrom.getAsInt(); }

    @Override public Answer discordFrom(int score) {
        if (score < 0 || score > 100) return no("Give a score from 0 to 100.");
        setDiscordFrom.accept(score);
        return yes(score == 0 ? "Discord hears about every find." : "Discord hears about finds with a score of " + score + " or more. The rest is only in the list of finds.");
    }

    @Override public String round() {
        Round now = round;
        return now == null ? null : now.doing();
    }

    /** What the pilot flies now. */
    private Flight course() { return round != null ? round : flight; }

    /** Once a second. */
    private void flyAround(PilotState s) {
        if (!isIn(s)) return;
        lowFor = Supplies.isLow(s) ? lowFor + 1 : 0;
        boolean stop = pilot.trip() != null || s.playerInControl();
        if (round != null) {
            if (stop || !current.equals(round.find().dimension()) || round.isSettled()) endRound();
            else if (!circles.getAsBoolean() || lowFor >= EMPTY_BAG || link.strangerNear()) round.goBack();
            return;
        }
        if (!rounds.isWaiting()) return;
        if (stop || !circles.getAsBoolean() || lowFor >= EMPTY_BAG || link.strangerNear() || flight != null && !current.equals(dimension) || current.equals("minecraft:the_nether")) {
            rounds.forget();
            return;
        }
        if (s.paused() || !s.gliding() || lowFor > 0) return;
        Vec2 from = new Vec2(s.x(), s.z());
        Find find = rounds.next(current, from, System.currentTimeMillis());
        if (find == null) return;
        Round next = Round.begin(find, from, s.yaw(), side, s.blocksPerSecond(), flight);
        next.onSave(this::save);
        if (flight == null) dimension = current;
        round = next;
        pilot.follow(next);
        save();
    }

    private void endRound() {
        Round was = leaveRound();
        if (was != null && pilot.course() == was) pilot.follow(current.equals(dimension) ? flight : null);
        save();
    }

    private Round leaveRound() {
        Round was = round;
        round = null;
        if (was != null && was.sawMuch()) wentAround.accept(was.find(), was.isWhole());
        return was;
    }

    /** Goes on with what was saved. Call once, when the pilot is ready and before Zenith connects. */
    public synchronized void begin() {
        if (height != null) pilot.flyAbove(height);
        if (course() != null) pilot.follow(course());
        if (paused) pilot.pause(true);
        if (loggedOut) link.logOut();
    }

    /** Someone logged it out with a command, so nothing may connect it again before {@link #start}. */
    @Override public boolean isLoggedOut() { return loggedOut; }
    @Override public long backAt() { return backAt; }

    /** Someone connected it in another way, such as Zenith's own command or by joining. That means they want it on.
     *  Without the lock, because the one who has it may be waiting for the connection.
     *  @return whether it was logged out until now */
    public boolean connected() {
        if (!loggedOut) return false;
        loggedOut = false;
        backAt = 0;
        save();
        return true;
    }

    public int statusMinutes() { return statusMinutes; }

    /** 0 turns it off. */
    public synchronized Answer statusEvery(int minutes) {
        if (minutes < 0 || minutes > 1440) return no("Give 0 to 1440 minutes. 0 turns it off.");
        statusMinutes = minutes;
        save();
        return yes(minutes == 0 ? "No more status messages." : "A status message every " + Times.text(minutes * 60) + ".");
    }

    /** What it was told to do and how that goes. */
    public String describe() {
        Flight now = course();
        return loggedOut ? "Logged out until you start it" : (paused ? "Paused, circling. " : "") + (pilot.trip() == null ? "" : "On a trip through the nether, " + pilot.trip() + ". Its course: ")
                + (now == null ? "No task, flying straight on" : now.describe());
    }

    @Override public Answer goThroughNether(double x, double z, There there) {
        ready(x, z, there);
        return goThroughNetherNow(x, z, there);
    }

    private synchronized Answer goThroughNetherNow(double x, double z, There there) {
        Answer wrong = check(false, x, z, there);
        if (wrong != null) return wrong;
        String why = pilot.refuseTrip(x, z);
        if (why != null) return no(why);
        Answer first = pilot.mineFirst(x, z, there);
        if (first != null) return first;
        Answer way = flyTo(x, z, there);
        String but = way.ok() ? pilot.warnTrip(x, z) : null;
        if (way.ok()) pilot.beginTrip(x, z);
        return way.ok() ? yes("Through the nether to about " + Flight.text(new Vec2(x, z)) + ". It lands at the next good place by day and makes a portal, and another one near the mark to come out. Then: "
                + there.after().name().toLowerCase(Locale.ROOT) + ". End it with: pilot nether stop." + replaced + (but == null ? "" : "\n\nCareful: " + but)) : way;
    }

    /** @param blocks the shortest trip through the nether that isn't refused */
    public void shortestTrip(IntSupplier blocks) { shortestTrip = blocks; }

    @Override public int netherFrom() { return Math.max(netherFrom, shortestTrip.getAsInt()); }

    @Override public synchronized Answer netherFrom(int blocks) {
        int least = shortestTrip.getAsInt();
        if (blocks < least || blocks > 2 * WORLD) return no(String.format(Locale.ROOT, "Give a number of blocks from %,d on. Shorter trips through the nether are refused.", least));
        netherFrom = blocks;
        save();
        return yes(String.format(Locale.ROOT, "For places you give, it takes the nether from %,d blocks on, when it has everything for it.", blocks));
    }

    @Override public Choice choose(double x, double z) {
        PilotState s = pilot.state();
        List<Item> items = pilot.items();
        Way way = Way.from(s, items, x, z, pace, pilot.savesElytra());
        return way == null ? Choice.NONE : Choice.of(way, NetherTrip.from(s, items, x, z, pilot.totemsNeeded(), pilot.minesEnderChests()), pilot.refuseTrip(x, z), netherFrom(), Times::text);
    }

    @Override public Answer travel(double x, double z, There there, boolean nether) {
        ready(x, z, there);
        return travelNow(x, z, there, nether);
    }

    private synchronized Answer travelNow(double x, double z, There there, boolean nether) {
        Choice now = choose(x, z);
        if (now.nether() != nether) return no("Nothing has started, because the best way has just changed. " + now.why());
        Answer a = nether ? goThroughNether(x, z, there) : flyTo(x, z, there);
        return a.ok() && !now.why().isEmpty() ? yes(now.why() + "\n" + a.text()) : a;
    }

    /** Nothing else can be flown from in there, and it can't wait in the air. */
    private Answer inside() { return pilot.inTheNether() ? no("It is on a trip and in the nether now. Wait until it is through, or end the trip with: pilot nether stop") : null; }

    @Override public Answer flyTo(double x, double z, There there) {
        ready(x, z, there);
        return flyToNow(x, z, there);
    }

    private synchronized Answer flyToNow(double x, double z, There there) {
        Answer wrong = inside() != null ? inside() : check(false, x, z, there);
        if (wrong != null) return wrong;
        Vec2 to = new Vec2(x, z), from = place();
        // From nowhere known any direction is fine.
        float yaw = from == null || from.distance(to) < 1 ? heading() : Flight.towards(from, to);
        int gap = there.gap() == 0 ? usualGap() : there.gap(), length = there.length() == 0 ? LANE : there.length();
        fly(switch (there.after()) {
            case SPIRAL -> pattern(Legs.spiral(to, straight(yaw), gap), to, true, there.all());
            case LANES -> pattern(Legs.lanes(to, Float.isFinite(there.yaw()) ? there.yaw() : straight(yaw), gap, length * 16.0), to, true, there.all());
            case CIRCLE -> new PointFlight(to, true, false, yaw);
            case STRAIGHT -> new PointFlight(to, false, false, yaw);
        });
        String then = switch (there.after()) {
            case SPIRAL -> "a spiral with gap " + gap;
            case LANES -> "lanes with gap " + gap + each(to, gap, length);
            case CIRCLE -> "circling there";
            case STRAIGHT -> "straight on";
        };
        return yes("Flying to " + Flight.text(to) + way(from, to) + ", then " + then + "." + leftOut() + replaced + offline() + careful());
    }

    /** How long one lane takes, for the answer. */
    private String each(Vec2 start, int gap, int length) { return ", about " + Times.text(Legs.lanes(start, 0, gap, length * 16.0).laneAndTurn() / Math.max(1, pace)) + " each"; }

    private String way(Vec2 from, Vec2 to) {
        return from == null ? "" : String.format(Locale.ROOT, " (%,d blocks, about %s)", Math.round(from.distance(to)), Times.text(from.distance(to) / pace));
    }

    @Override public Answer spiral(double x, double z, int gap) { return spiral(x, z, gap, null); }

    @Override public Answer spiral(double x, double z, int gap, Boolean all) {
        ready(x, z, new There(After.SPIRAL, gap, 0, Float.NaN, all));
        return spiralNow(x, z, gap, all);
    }

    private synchronized Answer spiralNow(double x, double z, int gap, Boolean all) {
        boolean here = Double.isNaN(x) && Double.isNaN(z);
        Answer wrong = inside() != null ? inside() : check(here, x, z, gap);
        if (wrong != null) return wrong;
        int chunks = gap == 0 ? usualGap() : gap;
        Vec2 start = here ? place() : new Vec2(x, z);
        fly(pattern(Legs.spiral(start, straight(heading()), chunks), start, !here, all));
        return yes("Spiral " + (here ? "from here" : "around " + Flight.text(start) + way(place(), start)) + ", gap " + chunks + " chunks." + leftOut() + replaced + offline() + careful());
    }

    @Override public Answer lanes(double x, double z, int gap, int laneLengthChunks, float yaw) { return lanes(x, z, gap, laneLengthChunks, yaw, null); }

    @Override public Answer lanes(double x, double z, int gap, int laneLengthChunks, float yaw, Boolean all) {
        ready(x, z, new There(After.LANES, gap, laneLengthChunks, yaw, all));
        return lanesNow(x, z, gap, laneLengthChunks, yaw, all);
    }

    private synchronized Answer lanesNow(double x, double z, int gap, int laneLengthChunks, float yaw, Boolean all) {
        boolean here = Double.isNaN(x) && Double.isNaN(z);
        Answer wrong = inside() != null ? inside() : check(here, x, z, new There(After.LANES, gap, laneLengthChunks, yaw));
        if (wrong != null) return wrong;
        int chunks = gap == 0 ? usualGap() : gap, length = laneLengthChunks == 0 ? LANE : laneLengthChunks;
        Vec2 start = here ? place() : new Vec2(x, z);
        fly(pattern(Legs.lanes(start, Float.isFinite(yaw) ? yaw : straight(heading()), chunks, length * 16.0), start, !here, all));
        return yes(String.format(Locale.ROOT, "Lanes %s, %,d chunks long, gap %d chunks.", here ? "from here" : "from " + Flight.text(start) + way(place(), start), length, chunks) + leftOut() + replaced + offline() + careful());
    }

    private Answer check(boolean here, double x, double z, There there) {
        Answer wrong = check(here, x, z, there.gap());
        return wrong == null && (there.length() < 0 || there.length() > 100_000) ? no("Give a lane length from 1 to 100000 chunks.") : wrong;
    }

    private Answer check(boolean here, double x, double z, int gap) {
        if (gap < 0 || gap > MAX_GAP) return no("Give a gap from 1 to " + MAX_GAP + " chunks.");
        if (here) return place() == null ? no("The account isn't in the world now, so I don't know where it is. Give X and Z.") : null;
        return inWorld(x, z) ? null : no("That is outside the world.");
    }

    @Override public Answer box(double x1, double z1, double x2, double z2, int gap) { return box(x1, z1, x2, z2, gap, null); }

    @Override public Answer box(double x1, double z1, double x2, double z2, int gap, Boolean all) {
        if (inside() != null) return inside();
        if (!inWorld(x1, z1) || !inWorld(x2, z2)) return no("That is outside the world.");
        if (gap < 0 || gap > MAX_GAP) return no("Give a gap from 1 to " + MAX_GAP + " chunks.");
        int chunks = gap == 0 ? usualGap() : gap;
        Box box = box(x1, z1, x2, z2);
        Vec2 from = place();
        Legs legs = Legs.box(box, from == null ? new Vec2(x1, z1) : from, chunks);
        double whole = legs.length() + legs.after(), blocks = whole;
        Looked looked = null;
        if (skips(all)) {
            looked = look(s -> s.start(box, from == null ? new Vec2(x1, z1) : from, chunks));
            if (looked.legs == null) return no("All of this box is already searched, so there is nothing to fly. To search it again, choose to search all of it, or add this word: all");
            legs = looked.legs;
            blocks = looked.blocks();
        }
        double seconds = blocks / pace;
        PatternFlight next = pattern(legs, legs.start(), true, all);
        if (looked != null && looked.unread > 0) next.reading();
        next.look(land(), true);
        return begin(next, String.format(Locale.ROOT, "Searching %,d x %,d chunks with gap %d. That is about %s of flying, and %s to get there.", box.width(), box.depth(),
                chunks, Times.text(seconds), from == null ? "some time" : Times.text(from.distance(legs.start()) / pace)) + (looked == null ? "" : leftOut(1 - blocks / whole, looked.unread, " of the way")));
    }

    private synchronized Answer begin(Flight next, String text) {
        if (inside() != null) return inside();
        fly(next);
        return yes(text + replaced + offline() + careful());
    }

    /**
     * Waits until the map is read where a spiral or lanes would begin. Without the lock, because logging out needs that too, and
     * can't wait when something is wrong.
     */
    private void ready(double x, double z, There there) {
        if (Thread.holdsLock(this) || there.after() != After.SPIRAL && there.after() != After.LANES || !skips(there.all())) return;
        Vec2 from = place(), to = Double.isNaN(x) ? from : new Vec2(x, z);
        if (to == null || check(false, to.x(), to.z(), there) != null) return;
        float yaw = Double.isNaN(x) || from == null || from.distance(to) < 1 ? heading() : Flight.towards(from, to);
        int gap = there.gap() == 0 ? usualGap() : there.gap(), length = there.length() == 0 ? LANE : there.length();
        Legs legs = there.after() == After.SPIRAL ? Legs.spiral(to, straight(yaw), gap) : Legs.lanes(to, Float.isFinite(there.yaw()) ? there.yaw() : straight(yaw), gap, length * 16.0);
        legs.skip(true, 0);
        look(any -> legs);
    }

    private boolean skips(Boolean all) { return !(all == null ? searchAll : all); }
    private WorldMap.Seen land() { return map.seen(current, searchedMonths); }

    /** @param legs as it is best begun, or null when nothing is left */
    private record Looked(Legs legs, Skip.Route route, int unread) {
        double blocks() { return legs == null ? 0 : legs.start().distance(route.corners().getFirst()) + route.after(); }
    }

    /** Waits a moment for the map, but never with the lock. */
    private Looked look(Function<Skip, Legs> what) {
        long until = Thread.holdsLock(this) ? 0 : System.currentTimeMillis() + READING;
        while (true) {
            Skip skip = new Skip(land());
            Legs legs = what.apply(skip);
            Skip.Route route = legs == null ? null : new Skip(land()).route(legs, 0);
            if (skip.unread() == 0 && (route == null || route.unread() == 0) || System.currentTimeMillis() >= until) return new Looked(legs, route, skip.unread() + (route == null ? 0 : route.unread()));
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                until = 0;
            }
        }
    }

    /** For the answer about a pattern that has just begun, and has no end. */
    private String leftOut() {
        if (!(flight instanceof PatternFlight p) || !p.skips()) return "";
        SavedTask s = new SavedTask();
        p.store(s);
        Looked l = look(any -> s.legs);
        p.look(land(), true);
        return leftOut(l.route.saved(), l.unread, " of the first " + l.route.looked() + (s.legs.shape() == Legs.Shape.SPIRAL ? " sides" : " lanes"));
    }

    private static String leftOut(double share, int unread, String of) {
        return (share < 0.01 ? " It leaves out land that is already searched, and there is hardly any here that makes the way shorter." : String.format(Locale.ROOT, " It leaves out land that is already searched, about %.0f%%%s.", share * 100, of))
                + (unread > 0 ? " It is still reading the map, so that can become more." : "");
    }

    @Override public boolean skips() { return !searchAll; }

    @Override public synchronized Answer skip(boolean on) {
        searchAll = !on;
        save();
        return yes(on ? "New spirals, lanes and boxes leave out land that is already searched. What it flies now stays as it is." : "New spirals, lanes and boxes search all of their land. What it flies now stays as it is.");
    }

    @Override public synchronized Answer skipNow(boolean on) {
        if (!(flight instanceof PatternFlight p)) return no("It isn't flying a spiral, lanes or a box now.");
        if (p.skips() == on) return yes(on ? "It leaves out searched land already." : "It searches all of its land already.");
        p.skip(on);
        if (on && current.equals(dimension)) p.look(land(), true);
        save();
        return yes(on ? "From here on it leaves out land that is already searched." : "From here on it searches all of its land. What it has left out until now stays left out. For that, start it again.");
    }

    @Override public int searchedFor() { return searchedMonths; }

    @Override public synchronized Answer searchedFor(int months) {
        if (months < 0 || months > MOST_MONTHS) return no("Give 0 to " + MOST_MONTHS + " months. 0 is for always.");
        searchedMonths = months;
        save();
        return yes(months == 0 ? "Land counts as searched for always." : "Land counts as searched for " + months + (months == 1 ? " month" : " months") + " after it was seen first.");
    }

    private static Box box(double x1, double z1, double x2, double z2) { return Box.of(chunk(x1), chunk(z1), chunk(x2), chunk(z2)); }
    private static int chunk(double v) { return (int) Math.floor(v / 16); }

    @Override public synchronized Answer trail() {
        if (inside() != null) return inside();
        Vec2 from = place();
        if (from == null) return no("The account isn't in the world now. Start a trail while it flies along one.");
        rememberTrail();
        boolean goOn = lastTrail != null && current.equals(trailDimension) && TrailFlight.distance(lastTrail, from) <= TRAIL_RESUME;
        if (!goOn) putAsideTrail();
        TrailBrain.Memory memory = goOn ? lastTrail : null;
        lastTrail = memory;
        trailDimension = current;
        int going = goOn ? splits.going() : 0;
        fly(trail(memory, heading()));
        if (goOn) trails.goOn();
        else trails.other(null);
        if (splits.get(going) != null) splits.goTo(splits.get(going));
        else if (goOn) splits.backTo(current, memory);
        return yes((goOn ? "Going on with the trail from " + Flight.text(memory.lastTrail()) + "." : "Following the trail it is flying along.") + replaced);
    }

    @Override public synchronized Answer trail(double x, double z, float yaw) {
        if (inside() != null) return inside();
        if (!inWorld(x, z)) return no("That is outside the world.");
        if (!Float.isFinite(yaw)) return no("Give the direction it goes on in.");
        Vec2 to = new Vec2(x, z), from = place();
        toTrail(to, yaw, Followed.Begin.FOUND, false);
        return yes("Flying to the trail at " + Flight.text(to) + way(from, to) + ", then following it." + replaced + offline());
    }

    /** The splits of older trails aren't handed on, or it would fly back to them from any distance when this one ends. */
    private void toTrail(Vec2 to, float yaw, Followed.Begin how, boolean byItself) {
        rememberTrail();
        putAsideTrail();
        lastTrail = new TrailBrain.Memory(to, yaw, 0, List.of(), List.of(), lastTrail != null && current.equals(trailDimension) ? lastTrail.stops() : null);
        trailDimension = current;
        fly(trail(lastTrail, yaw), null, byItself);
        trails.other(new FollowedTrails.Next(how, to));
    }

    /** All that was known about it. Its splits are kept in their own list too. */
    private void putAsideTrail() {
        if (lastTrail == null) return;
        String old = SavedTask.GSON.toJson(lastTrail);
        long now = System.currentTimeMillis();
        disk.replace(folder.resolve("trail-" + now + ".json"), () -> old);
        splits.wrote(now);
        trails.wrote(now);
    }

    @Override public List<Split> splits() {
        PilotState s = pilot.state();
        boolean follows = flight instanceof TrailFlight;
        int going = splits.going();
        return splits.all().stream().map(o -> {
            double blocks = isIn(s) && name(s.dimension()).equals(o.dimension()) ? o.at().distance(new Vec2(s.x(), s.z())) : Double.NaN;
            return new Split(o.number(), o.left(), o.dimension(), o.at().x(), o.at().z(), o.yaw(), o.seen(), blocks, blocks / Math.max(1, pace), follows && o.own(), o.number() == going);
        }).sorted(Comparator.comparingDouble(Split::blocks).thenComparing(Split::number, Comparator.reverseOrder())).toList();
    }

    @Override public synchronized Answer followSplit(int number) {
        if (inside() != null) return inside();
        Splits.One one = splits.get(number);
        if (one == null) return no("There is no saved split with number " + number + ". It may have been followed already. Nothing was changed.");
        if (pilot.trip() != null) return no("It is on a trip through the nether. Wait until that is over, or end it with: pilot nether stop. Nothing was changed.");
        if (number == splits.going()) return no("It is on the way to that one already.");
        Vec2 from = place(), to = one.at();
        if (!one.dimension().equals(current)) return otherDimension(one.dimension());
        Way way = from == null ? null : Way.of(pilot.state(), pilot.items(), from.distance(to), pace, pilot.savesElytra());
        toSplit(one, false);
        return yes("Flying to split " + number + " at " + Flight.text(to) + way(from, to) + ", then following it." + replaced + offline() + careful(way));
    }

    private void toSplit(Splits.One one, boolean byItself) {
        toTrail(one.at(), one.yaw(), one.left() ? Followed.Begin.WENT_ON : Followed.Begin.SPLIT, byItself);
        splits.goTo(one);
    }

    @Override public List<Followed> followed() { return trails.all(); }

    private void lookAtSplits(PilotState s) {
        if (flight instanceof TrailFlight t) splits.update(t.now(), dimension, isIn(s) && current.equals(dimension) ? new Vec2(s.x(), s.z()) : null, s == null ? 0 : s.yaw(), System.currentTimeMillis());
    }

    @Override public synchronized Answer zigzags(boolean leave) {
        leaveZigzags = leave;
        save();
        return yes(leave ? "It leaves a trail that zigzags when it knows a better one, and comes back later." : "It stays on trails that zigzag.");
    }

    /** Goes on with a pattern that Chxis Tools saved, on the same lines and from the same spot. The file stays. */
    public synchronized Answer importPattern() {
        if (inside() != null) return inside();
        Path from = folder.resolve(IMPORT);
        if (Files.notExists(from)) return no("There is no " + IMPORT + " in this account's folder. Copy the pattern file from Chxis Tools there first.");
        PatternFile p;
        try {
            p = PatternFile.read(from);
        } catch (PatternFile.Unusable e) {
            return no(e.getMessage() + " Nothing was changed.");
        } catch (IOException e) {
            return no("The file can't be read (" + e.getClass().getSimpleName() + "). Nothing was changed.");
        }
        Vec2 corner = p.pattern().corner(p.leg());
        Legs legs = inWorld(corner.x(), corner.z()) && inWorld(p.spot().x(), p.spot().z()) ? Legs.of(p.pattern(), p.box(), p.leg()) : null;
        if (legs == null) return no("The lines of this pattern can't be made the same here, so it isn't carried over. Nothing was changed.");
        double along = legs.progress(p.spot());
        if (along < -OFF_LINE || along > legs.length() + OFF_LINE || legs.point(along).distance(p.spot()) > OFF_LINE) {
            return no("The saved spot isn't on lane " + legs.lane() + " of the pattern, so the file doesn't fit together. Nothing was changed.");
        }
        String kept = "";
        if (flight != null) {
            Path old = folder.resolve("task-before-import-" + System.currentTimeMillis() + ".json");
            try {
                AtomicFile.write(old, json());
            } catch (IOException e) {
                return no("The task it has now couldn't be put aside (" + e.getClass().getSimpleName() + "). Nothing was changed.");
            }
            kept = " The task before it is kept in " + old.getFileName() + ".";
        }
        boolean wasPaused = paused;
        Vec2 here = place();
        Flight next = pattern(legs, p.spot(), false, true);
        fly(next);
        since = 0; // it began there, and the file doesn't say when
        save();
        if (wasPaused) pause();
        String shape = switch (legs.shape()) {
            case SPIRAL -> "Spiral";
            case LANES -> p.finished() ? "Lanes beside a box that is already searched" : "Lanes";
            case BOX -> "Box";
        };
        return yes(String.format(Locale.ROOT, "%s from Chxis Tools: gap %d, lane %,d, going on at %s%s in %s. The file doesn't say which dimension it is for, so check that. "
                + "The gap stays as it is until you change it, and the blocks flown so far aren't carried over.", shape, legs.gap(), legs.lane(), Flight.text(p.spot()),
                way(here, p.spot()), dimension.substring(dimension.indexOf(':') + 1).replace('_', ' ')) + kept + (wasPaused ? " It is paused, so resume it to go there." : "") + offline());
    }

    @Override public synchronized Answer gap(int chunks) {
        if (chunks < 0 || chunks > MAX_GAP) return no("Give a gap from 1 to " + MAX_GAP + " chunks.");
        if (!(flight instanceof PatternFlight p)) return no("It isn't flying a spiral, lanes or a box now. Give the gap when you start one.");
        int gap = chunks == 0 ? usualGap() : chunks;
        p.setGap(gap);
        save();
        return yes("The gap is " + gap + " chunks from the next lane on. What is searched stays searched.");
    }

    @Override public synchronized Answer height(int y) {
        if (y < 0 || y > 2000) return no("Give a height from 0 to 2000.");
        height = y;
        pilot.flyAbove(y);
        save();
        return yes("Staying above Y " + y + ".");
    }

    @Override public synchronized Answer strangers(int blocks) {
        if (blocks != 0 && (blocks < 16 || blocks > 512)) return no("Give a distance from 16 to 512 blocks, or off.");
        pilot.strangers(blocks);
        return yes(blocks == 0 ? "It stays online when strangers come close." : "It logs out when a stranger is closer than " + blocks + " blocks, and comes back by itself after a while.");
    }

    @Override public synchronized Answer pause() {
        if (!pilot.canPause()) return no("It is past the first portal of a trip through the nether, where it can't wait. It can be paused again when it is through, or end the trip with: pilot nether stop");
        paused = true;
        pilot.pause(true);
        save();
        return yes(pilot.trip() == null ? "Paused. It circles in the air until you resume."
                : "Paused, and the trip waits too. It circles in the air, or stands beside the portal when it has landed already, until you resume.");
    }

    /** A trip that landed because something ran out only goes on with more of it. */
    private Answer low() {
        String low = pilot.stillLow();
        return low == null ? null : no("It is still low in the nether, " + low + ". It stays there. Put more in its bag, and then start it again");
    }

    @Override public synchronized Answer resume() {
        paused = false;
        pilot.pause(false);
        if (pilot.trip() == null) pilot.takeOff();
        else if (low() != null) return low();
        else pilot.startAgain();
        save();
        return yes("Going on. " + describe() + "." + offline());
    }

    @Override public synchronized Answer logOut() {
        backAt = 0;
        out();
        return yes("Logging out. It stays out until you start it, and then goes on where it was.");
    }

    private void out() {
        loggedOut = true;
        save();
        link.logOut();
    }

    /** Logs out and comes back by itself, also when Zenith restarts meanwhile. */
    public synchronized void logOutFor(int minutes) {
        backAt = System.currentTimeMillis() + minutes * 60_000L;
        out();
    }

    @Override public synchronized Answer start() { return start(false); }

    private Answer start(boolean byItself) {
        PilotState s = pilot.state();
        if (low() != null) return low();
        loggedOut = false;
        backAt = 0;
        if (byItself) pilot.comeBack();
        else pilot.startAgain();
        save();
        if (s != null && s.online()) return yes("It is already online. " + describe() + ".");
        link.logIn();
        return yes("Logging in. " + describe() + ".");
    }

    @Override public OptionalLong estimate(double x1, double z1, double x2, double z2, int gap) {
        if (!inWorld(x1, z1) || !inWorld(x2, z2) || gap < 0 || gap > MAX_GAP) return OptionalLong.empty();
        Legs legs = Legs.box(box(x1, z1, x2, z2), new Vec2(x1, z1), gap == 0 ? usualGap() : gap);
        return OptionalLong.of(Math.round((legs.length() + legs.after()) / pace));
    }

    @Override public Estimate estimate(double x1, double z1, double x2, double z2, int gap, Boolean all) {
        OptionalLong whole = estimate(x1, z1, x2, z2, gap);
        if (whole.isEmpty() || !skips(all)) return new Estimate(whole, 0, false);
        int chunks = gap == 0 ? usualGap() : gap;
        Vec2 from = new Vec2(x1, z1);
        Legs legs = Legs.box(box(x1, z1, x2, z2), from, chunks);
        Looked l = look(s -> s.start(box(x1, z1, x2, z2), from, chunks));
        return new Estimate(OptionalLong.of(Math.round(l.blocks() / pace)), Math.max(0, 1 - l.blocks() / (legs.length() + legs.after())), l.unread > 0);
    }

    @Override public double pace() { return pace; }

    /** What the rest of the way takes, or null when there is no end or it can't be told. A trip through the nether counts for itself. */
    private Way rest() {
        Flight now = flight;
        Vec2 from = place();
        return now == null || from == null || pilot.trip() != null || !current.equals(dimension) ? null : Way.of(pilot.state(), pilot.items(), now.left(from), pace, pilot.savesElytra());
    }

    /** For the answer to an order. Whoever gave it knows it then. */
    private String careful() { return careful(rest()); }

    private String careful(Way way) {
        if (way == null || way.enough()) return "";
        warned = true;
        save();
        return " Careful: that probably won't last. To be safe it should have " + way.missing() + ".";
    }

    /** Once for each task, when it wasn't in the answer already. */
    private void warnOnce(PilotState s) {
        Way way = warned || s.playerInControl() || !s.gliding() ? null : rest();
        low = way == null || way.enough() ? 0 : low + 1;
        if (low < LOW_SECONDS) return;
        low = 0;
        warned = true;
        save();
        news.tell(true, Tone.WARNING, "It probably won't last that far", String.format(Locale.ROOT, "There are %,d blocks to go, about %s. To be safe it should have %s.", Math.round(way.blocks()), Times.text(way.seconds()), way.missing()),
                dimension, s.x(), s.z());
    }

    @Override public String planDimension() { return dimension; }

    @Override public Job job() {
        Flight now = flight;
        return now == null ? Job.NONE : now.job();
    }

    @Override public long jobSince() { return flight == null ? 0 : since; }

    @Override public Goal goal() {
        Flight now = flight;
        Vec2 to = now == null ? null : now.goal();
        if (to == null) return null;
        PilotState s = pilot.state();
        double blocks = Double.NaN, seconds = Double.NaN;
        boolean there = false;
        if (isIn(s)) {
            boolean same = name(s.dimension()).equals(dimension), nether = name(s.dimension()).equals("minecraft:the_nether") && "minecraft:overworld".equals(dimension);
            if (same || nether) blocks = Math.hypot(to.x() - s.x() * (nether ? 8 : 1), to.z() - s.z() * (nether ? 8 : 1));
            if (pilot.trip() != null) seconds = NetherTrip.usualSeconds(blocks, nether);
            else if (same) seconds = blocks / Math.max(1, pace);
            there = same && Double.isNaN(now.left(to));
        }
        return new Goal(dimension, to.x(), to.z(), blocks, seconds, there);
    }

    @Override public double[] plan(int points) {
        Flight now = course();
        if (now == null || points <= 0) return new double[0];
        List<Vec2> ahead = now.ahead(points);
        int n = Math.min(points, ahead.size());
        double[] plan = new double[2 * n];
        for (int i = 0; i < n; i++) {
            plan[2 * i] = ahead.get(i).x();
            plan[2 * i + 1] = ahead.get(i).z();
        }
        return plan;
    }

    /** Once a second, on any thread but the bot's. */
    public synchronized void tick() {
        if (loggedOut && backAt > 0 && System.currentTimeMillis() >= backAt) start(true);
        PilotState s = pilot.state();
        if (isIn(s)) {
            current = name(s.dimension());
            stayInDimension();
            if (s.gliding() && !s.paused()) {
                if (round == null) measure(s);
                // Only the last few minutes count.
                if (s.blocksPerSecond() > 5) pace += (Math.min(80, s.blocksPerSecond()) - pace) / 300;
            }
        }
        Flight now = flight;
        if (now != null) {
            List<Flight.Event> events = now.events();
            if (now instanceof TrailFlight t) trails.walk(t.now(), dimension, System.currentTimeMillis());
            for (Flight.Event e : events) happened(e);
        }
        if (flight instanceof PatternFlight p && p.skips() && current.equals(dimension)) p.look(land(), looks++ % LOOK == 0);
        lookAtSplits(s);
        flyAround(s);
        if (isIn(s)) warnOnce(s);
    }

    /** A task is for one dimension. In another one, after dying or a portal, it waits. */
    private void stayInDimension() {
        if (flight == null) return;
        boolean fits = current.equals(dimension);
        if (fits && pilot.course() != course()) pilot.follow(course());
        if (!fits && pilot.course() == course()) pilot.follow(null);
        if (!fits && !toldWaiting && pilot.trip() == null) news.tell(true, Tone.WARNING, "The task is waiting", "It belongs to " + dimension + ", but the account is in " + current
                + " now. It flies straight on until it is back or gets a new task.", null, Double.NaN, Double.NaN);
        toldWaiting = !fits && pilot.trip() == null;
    }

    /** Counted two chunks behind the account, because the newest rows may still be on their way. */
    private void measure(PilotState s) {
        double r = Math.toRadians(straight(s.yaw()));
        int dx = (int) Math.round(-Math.sin(r)), dz = (int) Math.round(Math.cos(r));
        int x = chunk(s.x()) - 2 * dx, z = chunk(s.z()) - 2 * dz, n = 0;
        while (n < 32 && link.chunkLoaded(x - dz * (n + 1), z + dx * (n + 1)) && link.chunkLoaded(x + dz * (n + 1), z - dx * (n + 1))) n++;
        sides.addLast(n);
        if (sides.size() < 12) return;
        // A low but typical value, since too small a gap only costs time.
        int typical = sides.stream().sorted().toList().get(3);
        if (typical >= 2) side = typical;
        sides.clear();
    }

    private int usualGap() { return side < 2 ? GUESSED_GAP : Math.max(1, 2 * side + 1 - OVERLAP); }

    private void happened(Flight.Event e) {
        String at = Flight.text(e.at()), followed = String.format(Locale.ROOT, " %,d blocks followed.", Math.round(e.followed()));
        trails.happened(e, dimension, System.currentTimeMillis());
        switch (e.kind()) {
            case ARRIVED -> tell(false, Tone.GOOD, "Arrived", "At " + at + ". " + describe() + ".", e);
            case BOX_DONE -> {
                if (flight instanceof PatternFlight p) p.goOn();
                tell(true, Tone.GOOD, "The whole box is searched", "Going on with more lanes beside it.", e);
            }
            case TRAIL_FOUND -> tell(false, Tone.GOOD, "Trail found", at, e);
            case TRAIL_FOUND_AGAIN -> tell(false, Tone.GOOD, "Found the trail again", at, e);
            case TRAIL_LOST -> tell(false, Tone.WARNING, "Lost the trail, searching for it", at + "." + followed, e);
            case TRAIL_ENDED -> tell(true, Tone.WARNING, "Trail ended", at + "." + followed, e);
            case BRANCH_SAVED -> tell(false, Tone.INFO, "The trail splits, saved the other branch", at, e);
            case BRANCH_TAKEN -> tell(false, Tone.INFO, "Going to check a side trail", at, e);
            case STOP -> tell(false, Tone.INFO, "Someone stopped or logged in here", at, e);
            case ZIGZAG -> tell(false, Tone.INFO, "This trail zigzags", at + "." + followed + " No better trail is known, so it goes on until it finds one.", e);
            case CORRECTED -> tell(false, Tone.INFO, "Turned back to its own trail", at + ". Another trail crosses it there, saved for later.", e);
            case ZIGZAG_LEFT -> tell(false, Tone.INFO, "Left a zigzag for a better trail", at + "." + followed + " Saved, and followed later when there is nothing better.", e);
            case TRAIL_FINISHED, FAILED -> {
                boolean failed = e.kind() == Flight.Kind.FAILED;
                rememberTrail();
                lookAtSplits(pilot.state());
                String went = "No task.";
                Vec2 from = place();
                // Only close by. Further away someone has to ask for it.
                Splits.One near = failed || from == null || !current.equals(dimension) ? null : splits.nearest(current, from, TRAIL_RESUME);
                if (near != null) {
                    toSplit(near, true);
                    went = "Going on with split " + near.number() + ", which it saved before" + way(from, near.at()) + ".";
                } else if (from != null) {
                    int gap = usualGap();
                    fly(pattern(Legs.spiral(from, straight(heading()), gap), from, false, null), null, true);
                    went = "Going on with a spiral, gap " + gap + ".";
                }
                // A finished one has nothing to go on with, so the next is a new trail.
                if (!failed && near == null) lastTrail = null;
                save();
                tell(true, failed ? Tone.PROBLEM : Tone.INFO, failed ? "Following the trail failed" : "No more trail to follow", went, e);
            }
        }
        switch (e.kind()) {
            case TRAIL_ENDED -> note(e, "Trail ended", followed.trim());
            case BRANCH_SAVED -> note(e, "Side trail", "The trail splits here.");
            case STOP -> note(e, "Someone stopped here", "They stood still or logged in. Can be wrong on wide trails.");
            case ZIGZAG_LEFT -> note(e, "Left a zigzag", "The trail goes back and forth here. Saved for later.");
            default -> { }
        }
        save();
    }

    private void note(Flight.Event e, String title, String why) {
        PilotState s = pilot.state();
        notes.accept(new Find(System.currentTimeMillis(), trailDimension, (int) Math.floor(e.at().x()), s == null ? 0 : (int) Math.floor(s.y()),
                (int) Math.floor(e.at().z()), title, why, false));
    }

    private void tell(boolean ping, Tone tone, String title, String text, Flight.Event e) { news.tell(ping, tone, title, text, dimension, e.at().x(), e.at().z()); }

    /** @param all whether it also searches what is searched already, or null for the usual */
    private PatternFlight pattern(Legs legs, Vec2 spot, boolean arriving, Boolean all) {
        legs.skip(skips(all), 0);
        return new PatternFlight(legs, spot, arriving, () -> pace);
    }

    private Flight trail(TrailBrain.Memory memory, float yaw) {
        String where = trailDimension == null ? current : trailDimension;
        return new TrailFlight(memory, yaw, (x, z) -> map.age(where, x, z), link::chunkLoaded, () -> System.nanoTime() / 1_000_000, () -> leaveZigzags);
    }

    private void fly(Flight next) { fly(next, null); }

    private void fly(Flight next, KeptPatterns.One again) { fly(next, again, false); }

    /** @param again the kept one that this is, or null. @param byItself nobody ordered it */
    private void fly(Flight next, KeptPatterns.One again, boolean byItself) {
        rememberTrail();
        KeptPatterns.One old = keepsThis() ? now() : null, gone = old == null && again == null ? null : kept.change(old, again);
        replaced = old == null ? "" : (again == null ? " What it flew before is kept, so you can go on with it: pilot continue." : " What it flew until now is kept too.")
                + (gone == null ? "" : " The oldest one had to make room for it: " + text(gone) + ", at " + Flight.text(gone.spot()) + ".");
        next.onSave(this::save);
        leaveRound();
        TrailFlight.Now trail = flight instanceof TrailFlight t ? t.now() : null;
        splits.leave(trail, dimension, System.currentTimeMillis());
        trails.leave(trail, dimension, System.currentTimeMillis());
        dimension = current;
        toldWaiting = warned = false;
        low = 0;
        flight = next;
        since = again == null ? System.currentTimeMillis() : again.since();
        paused = false;
        pilot.follow(next);
        pilot.pause(false);
        if (byItself) pilot.nextByItself();
        else pilot.takeOff();
        save();
        if (again != null) kept.settle();
    }

    /** The pattern that it flies as it is now, or null. */
    private KeptPatterns.One now() {
        if (!(flight instanceof PatternFlight p) || dimension == null) return null;
        SavedTask s = new SavedTask();
        p.store(s);
        return new KeptPatterns.One(System.currentTimeMillis(), since, dimension, s.legs, s.spot);
    }

    private PatternFlight flight(KeptPatterns.One one) { return new PatternFlight(one.legs().copy(), one.spot(), false, () -> pace); }
    private String text(KeptPatterns.One one) { return flight(one).describe(); }

    @Override public boolean keepsThis() { return flight instanceof PatternFlight p && p.isWorthKeeping(); }

    @Override public List<Kept> kept() {
        PilotState s = pilot.state();
        List<KeptPatterns.One> all = kept.all();
        return all.stream().map(one -> {
            Vec2 to = one.spot();
            double blocks = isIn(s) && name(s.dimension()).equals(one.dimension()) ? to.distance(new Vec2(s.x(), s.z())) : Double.NaN;
            String nether = blocks >= netherFrom() ? throughNether(to, all.indexOf(one) + 1 + " nether") : null;
            return new Kept(one.kept(), one.dimension(), text(one), to.x(), to.z(), blocks, blocks / Math.max(1, pace), nether);
        }).toList();
    }

    /** Why the nether is the better way to where a pattern goes on, and how to order that, or null. Nothing takes it by itself. */
    private String throughNether(Vec2 to, String order) {
        Choice way = choose(to.x(), to.z());
        return way.nether() ? way.why() + " For that: pilot continue " + order : null;
    }

    @Override public synchronized Answer goOnThroughNether(long at) {
        if (inside() != null) return inside();
        KeptPatterns.One one = at == 0 ? now() : kept.get(at);
        if (at == 0 ? job().back() == null || one == null : one == null) return no(at == 0 ? "It isn't flying back to a pattern now. Nothing was changed." : "That one isn't kept any more. Nothing was changed.");
        place();
        if (!one.dimension().equals(current)) return otherDimension(one.dimension());
        Vec2 to = one.spot();
        String why = pilot.refuseTrip(to.x(), to.z());
        if (why != null) return no(why + " Nothing was changed.");
        PatternFlight next = flight(one);
        replaced = "";
        if (at != 0) fly(next, one);
        else if (paused) resume();
        String but = pilot.warnTrip(to.x(), to.z());
        pilot.beginTrip(to.x(), to.z());
        return yes("Through the nether to about " + Flight.text(to) + ", and then it goes on with this: " + next.describe() + ". End the trip with: pilot nether stop." + replaced + (but == null ? "" : "\n\nCareful: " + but));
    }

    private Answer otherDimension(String where) {
        return no("That one is in the " + plain(where) + ", and the account " + (place() == null ? "was last in the " : "is in the ") + plain(current) + ". Go on with it when the account is there. Nothing was changed.");
    }

    @Override public synchronized Answer goOnWith(long at) {
        if (inside() != null) return inside();
        KeptPatterns.One one = kept.get(at);
        if (one == null) return no("That one isn't kept any more. Nothing was changed.");
        if (pilot.trip() != null) return no("It is on a trip through the nether. Wait until that is over, or end it with: pilot nether stop. Nothing was changed.");
        Vec2 from = place(), to = one.spot();
        if (!one.dimension().equals(current)) return otherDimension(one.dimension());
        PatternFlight next = flight(one);
        next.look(land(), true);
        // The way back, and for a box also what is left of it.
        double rest = next.left(to), blocks = from == null ? Double.NaN : from.distance(to) + (Double.isNaN(rest) ? 0 : rest);
        Way way = Way.of(pilot.state(), pilot.items(), blocks, pace, pilot.savesElytra());
        fly(next, one);
        String nether = from == null || from.distance(to) < netherFrom() ? null : throughNether(to, "nether");
        return yes("Going on with this: " + next.describe() + ". It was left at " + Flight.text(to) + way(from, to) + "." + replaced
                + (nether == null ? "" : " It flies there over land. " + nether) + offline() + careful(way));
    }

    private static String plain(String dimension) { return dimension.substring(dimension.indexOf(':') + 1).replaceFirst("^the_", "").replace('_', ' '); }

    private void rememberTrail() {
        if (!(flight instanceof TrailFlight t)) return;
        SavedTask s = new SavedTask();
        t.store(s);
        lastTrail = s.memory;
    }

    /** Safe on any thread, and never waits. The newest state is read when it is written. */
    public void save() { disk.replace(file, this::json); }

    String json() { return SavedTask.GSON.toJson(moment()); }

    /** Everything as it is at one moment, never in the middle of an order. */
    private synchronized SavedTask moment() {
        SavedTask s = new SavedTask();
        s.memory = lastTrail;
        Flight now = flight;
        if (now != null) now.store(s);
        Round around = round;
        if (around != null) around.store(s);
        s.trailDimension = trailDimension;
        s.dimension = dimension;
        s.paused = paused;
        // In this order, because connected() clears them without the lock.
        long back = backAt;
        s.loggedOut = loggedOut;
        s.backAt = s.loggedOut ? back : 0;
        s.warned = warned;
        s.netherFrom = netherFrom;
        s.since = since;
        s.height = height;
        s.leaveZigzags = leaveZigzags;
        s.side = side;
        s.pace = pace;
        s.statusMinutes = statusMinutes;
        s.searchAll = searchAll ? true : null;
        s.searchedMonths = searchedMonths == MONTHS ? null : searchedMonths;
        return s;
    }

    private static boolean isIn(PilotState s) { return s != null && s.online() && !s.inQueue() && s.dimension() != null && !s.dimension().isEmpty(); }

    /** Where the account is, or null when it isn't in the world. */
    private Vec2 place() {
        PilotState s = pilot.state();
        if (!isIn(s)) return null;
        current = name(s.dimension());
        return new Vec2(s.x(), s.z());
    }

    private float heading() {
        PilotState s = pilot.state();
        return isIn(s) && Float.isFinite(s.yaw()) ? s.yaw() : 0;
    }

    /** The closest of the four main directions. */
    private static float straight(float yaw) { return Math.round(yaw / 90) * 90; }

    private static String name(String dimension) { return dimension.contains(":") ? dimension : "minecraft:" + dimension; }

    private String offline() { return loggedOut ? " It is logged out, so start it first." : place() == null ? " It begins when the account is in the world." : ""; }

    private static boolean inWorld(double x, double z) { return Math.abs(x) <= WORLD && Math.abs(z) <= WORLD; }

    private static Answer yes(String text) { return new Answer(true, text); }
    private static Answer no(String text) { return new Answer(false, text); }
}
