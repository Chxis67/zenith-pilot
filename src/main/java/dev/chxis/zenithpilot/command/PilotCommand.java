package dev.chxis.zenithpilot.command;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.zenith.command.api.Command;
import com.zenith.command.api.CommandCategory;
import com.zenith.command.api.CommandContext;
import com.zenith.command.api.CommandUsage;
import com.zenith.discord.Embed;
import dev.chxis.zenithpilot.core.Finds;
import dev.chxis.zenithpilot.core.Item;
import dev.chxis.zenithpilot.core.Leads;
import dev.chxis.zenithpilot.core.NetherTrip;
import dev.chxis.zenithpilot.core.Pilot;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.Tasks.After;
import dev.chxis.zenithpilot.core.Tasks.Answer;
import dev.chxis.zenithpilot.core.Tasks.There;
import dev.chxis.zenithpilot.core.Way;
import dev.chxis.zenithpilot.core.WorldMap;
import dev.chxis.zenithpilot.task.Diary;
import dev.chxis.zenithpilot.task.FlightTasks;
import dev.chxis.zenithpilot.task.News.Tone;
import dev.chxis.zenithpilot.task.Takes;
import dev.chxis.zenithpilot.task.Times;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import static com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg;
import static com.mojang.brigadier.arguments.DoubleArgumentType.getDouble;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;

/**
 * Everything the pilot can be told, for Discord, the terminal and in the game. Only for the account owner, as Zenith
 * knows them: the owner role in Discord, the account itself in the game, and whoever has the terminal.
 */
public final class PilotCommand extends Command {
    private static final Map<String, Float> DIRECTIONS = Map.of("south", 0f, "west", 90f, "north", 180f, "east", -90f);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH);
    private static final String NOTHING_KEPT = "Nothing is kept. When something else replaces a spiral, lanes or a box that isn't done, it is kept here.";
    private static final int ACROSS = 4096, SUGGESTIONS = 5, SPLITS = 10;

    private final FlightTasks tasks;
    private final Finds finds;
    private final Leads leads;
    private final Pilot pilot;
    private final WorldMap map;
    private final Diary diary;

    public PilotCommand(FlightTasks tasks, Finds finds, Leads leads, Pilot pilot, WorldMap map, Diary diary) {
        this.tasks = tasks;
        this.finds = finds;
        this.leads = leads;
        this.pilot = pilot;
        this.map = map;
        this.diary = diary;
    }

    @Override public CommandUsage commandUsage() {
        return CommandUsage.builder()
                .name("pilot")
                .aliases("p")
                .category(CommandCategory.MODULE)
                .description("Flies the account by itself. Coordinates are blocks, gaps and lengths are chunks.")
                .usageLines(
                        "status",
                        "goto <x> <z> [spiral/lanes/circle/straight]",
                        "goto <x> <z> <nether/overworld> [spiral/lanes/circle/straight]",
                        "spiral [gap] [all/skip]",
                        "spiral <x> <z> [gap] [all/skip]",
                        "lanes [gap] or lanes here <gap> <length> [north/east/south/west] [all/skip]",
                        "lanes <x> <z> [gap] [length] [north/east/south/west] [all/skip]",
                        "box <x1> <z1> <x2> <z2> [gap] [all/skip]",
                        "estimate <x1> <z1> <x2> <z2> [gap] [all/skip]",
                        "skip <on/off>",
                        "skip now <on/off>",
                        "skip months <number, 0 is always>",
                        "nether <x> <z>",
                        "nether stop",
                        "nether from <blocks>",
                        "totems <number/always>",
                        "trail",
                        "trail <x> <z> <yaw>",
                        "splits",
                        "splits follow <number>",
                        "zigzags <leave/follow>",
                        "gap <chunks/auto>",
                        "saved",
                        "continue [number] [nether]",
                        "height <y>",
                        "strangers <blocks/off>",
                        "land",
                        "portal [through]",
                        "ground <on/off>",
                        "circle <on/off>",
                        "swap <on/off>",
                        "airplace <on/off>",
                        "remember <on/off>",
                        "moments",
                        "moments <on/off>",
                        "pause",
                        "resume",
                        "import",
                        "logout",
                        "start",
                        "map [blocks across]",
                        "map <x> <z> [blocks across]",
                        "finds [count]",
                        "finds discord <score 0-100, 0 is all>",
                        "suggest",
                        "updates <minutes, 0 is off>",
                        "today",
                        "summary <hour/off>")
                .build();
    }

    @Override public LiteralArgumentBuilder<CommandContext> register() {
        var goToZ = place("z", c -> travel(c, After.SPIRAL));
        var over = answer(literal("overworld"), c -> goTo(c, After.SPIRAL));
        var through = answer(literal("nether"), c -> through(c, After.SPIRAL));
        for (After after : After.values()) {
            String name = after.name().toLowerCase(Locale.ROOT);
            if (after == After.SPIRAL || after == After.LANES) {
                goToZ.then(search(literal(name), (c, all) -> travel(c, after, all)));
                over.then(search(literal(name), (c, all) -> goTo(c, after, all)));
                through.then(search(literal(name), (c, all) -> through(c, after, all)));
                continue;
            }
            goToZ.then(answer(literal(name), c -> travel(c, after)));
            over.then(answer(literal(name), c -> goTo(c, after)));
            through.then(answer(literal(name), c -> through(c, after)));
        }
        goToZ.then(through).then(over);

        return command("pilot").requires(Command::validateAccountOwner)
                .executes(c -> { status(c.getSource()); })
                .then(literal("status").executes(c -> { status(c.getSource()); }))
                .then(literal("goto").then(number("x").then(goToZ)))
                .then(search(literal("spiral"), (c, all) -> tasks.spiral(Double.NaN, Double.NaN, 0, all))
                        .then(search(gap(), (c, all) -> tasks.spiral(Double.NaN, Double.NaN, getInteger(c, "gap"), all)))
                        .then(number("x").then(search(number("z"), (c, all) -> tasks.spiral(x(c), z(c), 0, all))
                                .then(search(gap(), (c, all) -> tasks.spiral(x(c), z(c), getInteger(c, "gap"), all))))))
                .then(search(literal("lanes"), (c, all) -> tasks.lanes(Double.NaN, Double.NaN, 0, 0, Float.NaN, all))
                        .then(search(gap(), (c, all) -> tasks.lanes(Double.NaN, Double.NaN, getInteger(c, "gap"), 0, Float.NaN, all)))
                        .then(literal("here").then(lanes(false)))
                        .then(number("x").then(search(number("z"), (c, all) -> tasks.lanes(x(c), z(c), 0, 0, Float.NaN, all)).then(lanes(true)))))
                .then(literal("box").then(corners((c, all) -> box(c, 0, all), (c, all) -> box(c, getInteger(c, "gap"), all))))
                .then(literal("estimate").then(corners((c, all) -> estimate(c, 0, all), (c, all) -> estimate(c, getInteger(c, "gap"), all))))
                .then(literal("skip").then(answer(literal("on"), c -> tasks.skip(true))).then(answer(literal("off"), c -> tasks.skip(false)))
                        .then(literal("now").then(answer(literal("on"), c -> tasks.skipNow(true))).then(answer(literal("off"), c -> tasks.skipNow(false))))
                        .then(literal("months").then(answer(argument("months", integer(0, 120)), c -> tasks.searchedFor(getInteger(c, "months"))))))
                .then(literal("nether").then(number("x").then(number("z").executes(c -> { nether(c.getSource(), x(c), z(c)); })))
                        .then(answer(literal("stop"), c -> pilot.stopTrip()))
                        .then(literal("from").then(answer(argument("blocks", integer(0)), c -> tasks.netherFrom(getInteger(c, "blocks"))))))
                .then(answer(literal("trail"), c -> tasks.trail())
                        .then(number("x").then(number("z").then(answer(argument("yaw", integer(-360, 360)), c -> tasks.trail(x(c), z(c), getInteger(c, "yaw")))))))
                .then(literal("splits").executes(c -> { splits(c.getSource()); })
                        .then(literal("follow").then(answer(argument("number", integer(1)), c -> tasks.followSplit(getInteger(c, "number"))))))
                .then(literal("zigzags").then(answer(literal("leave"), c -> tasks.zigzags(true))).then(answer(literal("follow"), c -> tasks.zigzags(false))))
                .then(literal("saved").executes(c -> { saved(c.getSource()); }))
                .then(answer(literal("continue"), c -> goOn(1, false)).then(answer(literal("nether"), c -> goOn(backAlready() ? 0 : 1, true)))
                        .then(answer(argument("number", integer(1)), c -> goOn(getInteger(c, "number"), false)).then(answer(literal("nether"), c -> goOn(getInteger(c, "number"), true)))))
                .then(literal("gap").then(gap(c -> tasks.gap(getInteger(c, "gap")))).then(answer(literal("auto"), c -> tasks.gap(0))))
                .then(literal("height").then(answer(argument("y", integer()), c -> tasks.height(getInteger(c, "y")))))
                .then(literal("strangers").then(answer(argument("blocks", integer()), c -> tasks.strangers(getInteger(c, "blocks"))))
                        .then(answer(literal("off"), c -> tasks.strangers(0))))
                .then(literal("totems").then(answer(argument("number", integer(1, 36)), c -> totems(getInteger(c, "number")))).then(answer(literal("always"), c -> totems(-1))))
                .then(answer(literal("land"), c -> pilot.land()))
                .then(answer(literal("portal"), c -> pilot.portal(false)).then(answer(literal("through"), c -> pilot.portal(true))))
                .then(literal("ground").then(answer(literal("on"), c -> ground(true))).then(answer(literal("off"), c -> ground(false))))
                .then(literal("circle").then(answer(literal("on"), c -> tasks.circleFinds(true))).then(answer(literal("off"), c -> tasks.circleFinds(false))))
                .then(literal("swap").then(answer(literal("on"), c -> pilot.saveElytra(true))).then(answer(literal("off"), c -> pilot.saveElytra(false))))
                .then(literal("airplace").then(answer(literal("on"), c -> pilot.airPortals(true))).then(answer(literal("off"), c -> pilot.airPortals(false))))
                .then(literal("remember").then(answer(literal("on"), c -> pilot.rememberNether(true))).then(answer(literal("off"), c -> pilot.rememberNether(false))))
                .then(literal("moments").executes(c -> { moments(c.getSource()); })
                        .then(answer(literal("on"), c -> pilot.recordMoments(true))).then(answer(literal("off"), c -> pilot.recordMoments(false))))
                .then(answer(literal("pause"), c -> tasks.pause()))
                .then(answer(literal("resume"), c -> tasks.resume()))
                .then(answer(literal("import"), c -> tasks.importPattern()))
                .then(answer(literal("logout"), c -> tasks.logOut()))
                .then(answer(literal("start"), c -> tasks.start()))
                .then(literal("map").executes(c -> { map(c.getSource(), ACROSS); })
                        .then(argument("across", across()).executes(c -> { map(c.getSource(), getInteger(c, "across")); }))
                        .then(number("x").then(number("z").executes(c -> { map(c.getSource(), x(c), z(c), ACROSS); })
                                .then(argument("across", across()).executes(c -> { map(c.getSource(), x(c), z(c), getInteger(c, "across")); })))))
                .then(literal("finds").executes(c -> { finds(c.getSource(), 10); })
                        .then(argument("count", integer(1, 50)).executes(c -> { finds(c.getSource(), getInteger(c, "count")); }))
                        .then(literal("discord").then(answer(argument("score", integer(0, 100)), c -> tasks.discordFrom(getInteger(c, "score"))))))
                .then(literal("suggest").executes(c -> { suggest(c.getSource()); }))
                .then(literal("updates").then(answer(argument("minutes", integer()), c -> tasks.statusEvery(getInteger(c, "minutes")))))
                .then(literal("today").executes(c -> { today(c.getSource()); }))
                .then(literal("summary").then(answer(argument("hour", integer(0, 23)), c -> diary.every(getInteger(c, "hour"), System.currentTimeMillis())))
                        .then(answer(literal("off"), c -> diary.every(-1, System.currentTimeMillis()))));
    }

    /** It chooses the way itself. */
    private Answer travel(com.mojang.brigadier.context.CommandContext<CommandContext> c, After after) { return travel(c, after, null); }
    private Answer goTo(com.mojang.brigadier.context.CommandContext<CommandContext> c, After after) { return goTo(c, after, null); }
    private Answer through(com.mojang.brigadier.context.CommandContext<CommandContext> c, After after) { return through(c, after, null); }
    private static There there(After after, Boolean all) { return new There(after, 0, 0, Float.NaN, all); }

    private Answer travel(com.mojang.brigadier.context.CommandContext<CommandContext> c, After after, Boolean all) {
        List<Item> items = pilot.items();
        PilotState s = pilot.state();
        boolean nether = tasks.choose(x(c), z(c)).nether();
        NetherTrip trip = nether ? NetherTrip.from(s, items, x(c), z(c)) : null;
        Way way = nether ? null : Way.from(s, items, x(c), z(c), tasks.pace(), pilot.savesElytra());
        return with(tasks.travel(x(c), z(c), there(after, all), nether), trip != null ? Takes.line(trip, items, pilot.savesElytra()) : way != null ? Takes.line(way, items, pilot.savesElytra()) : "");
    }

    private Answer goTo(com.mojang.brigadier.context.CommandContext<CommandContext> c, After after, Boolean all) {
        List<Item> items = pilot.items();
        Way way = Way.from(pilot.state(), items, x(c), z(c), tasks.pace(), pilot.savesElytra());
        return with(tasks.flyTo(x(c), z(c), there(after, all)), way == null ? "" : Takes.line(way, items, pilot.savesElytra()));
    }

    private Answer through(com.mojang.brigadier.context.CommandContext<CommandContext> c, After after, Boolean all) {
        List<Item> items = pilot.items();
        NetherTrip trip = NetherTrip.from(pilot.state(), items, x(c), z(c));
        return with(tasks.goThroughNether(x(c), z(c), there(after, all)), trip == null ? "" : Takes.line(trip, items, pilot.savesElytra()));
    }

    /** Adds what it takes when it goes. */
    private static Answer with(Answer a, String takes) { return a.ok() && !takes.isEmpty() ? new Answer(true, a.text() + "\n\n" + takes) : a; }

    private Answer totems(int limit) {
        pilot.totems(limit);
        return new Answer(true, (limit < 0 ? "In the nether it logs out after every totem that goes off."
                : "In the nether it goes on after a totem went off while at least " + limit + (limit == 1 ? " is" : " are") + " left, with the one in the hand. A trip needs " + (limit + 1) + " to start.")
                + " In the overworld it always logs out.");
    }

    private Answer ground(boolean on) {
        if (!on && pilot.inTheNether()) return new Answer(false, "It is on a trip and in the nether now, and couldn't get out of there without it.");
        pilot.groundWork(on);
        return new Answer(true, on ? "It can land and build a portal when you tell it to, and takes off with few rockets." : "It doesn't land any more.");
    }

    /** On the way back to a pattern over land. */
    private boolean backAlready() { return tasks.job().back() != null; }

    /** @param number as in the list, where 1 is the newest, or 0 for the one it is flying back to */
    private Answer goOn(int number, boolean nether) {
        if (number == 0) return tasks.goOnThroughNether(0);
        var kept = tasks.kept();
        if (kept.isEmpty()) return new Answer(false, NOTHING_KEPT);
        return number > kept.size() ? new Answer(false, "There " + (kept.size() == 1 ? "is only one." : "are only " + kept.size() + ".") + " See them with: pilot saved") : nether ? tasks.goOnThroughNether(kept.get(number - 1).at()) : tasks.goOnWith(kept.get(number - 1).at());
    }

    private void saved(CommandContext c) {
        var kept = tasks.kept();
        StringBuilder text = new StringBuilder(kept.isEmpty() ? NOTHING_KEPT : "");
        for (int i = 0; i < kept.size(); i++) {
            var k = kept.get(i);
            text.append("**").append(i + 1).append(".** ").append(k.text()).append("\nGoes on at ").append(Look.place(k.dimension(), k.x(), 0, k.z()).replace(", Y 0", "").replace("\n", ", "));
            if (Double.isFinite(k.blocks())) text.append(String.format(Locale.ROOT, ", %,.0f blocks away, about %s", k.blocks(), Times.text(k.seconds())));
            text.append("\nKept ").append(TIME.format(Instant.ofEpochMilli(k.at()).atZone(ZoneId.systemDefault())));
            if (k.nether() != null) text.append("\n").append(k.nether());
            text.append("\n\n");
        }
        if (!kept.isEmpty()) text.append("`.pilot continue 1` goes on with the newest.").append(tasks.keepsThis() ? " What it flies now is kept too then." : "");
        title(c, "Kept to go on with", Tone.INFO).description(text.toString());
    }

    private void splits(CommandContext c) {
        var all = tasks.splits();
        StringBuilder text = new StringBuilder(all.isEmpty() ? "No split is saved. When a trail splits, the way it doesn't take is kept here, and so is a trail that it leaves for something else." : "");
        int shown = 0;
        for (var s : all) {
            String one = "**" + s.number() + ".** " + (s.left() ? "A trail it left here" : "A split") + ", going " + Look.compass(s.yaw()) + "\n"
                    + Look.place(s.dimension(), s.x(), 0, s.z()).replace(", Y 0", "").replace("\n", ", ")
                    + (Double.isFinite(s.blocks()) ? String.format(Locale.ROOT, ", %,.0f blocks away, about %s", s.blocks(), Times.text(s.seconds())) : "")
                    + "\n" + (s.seen() == 0 ? "It isn't known when it was seen" : (s.left() ? "Left " : "Seen ") + TIME.format(Instant.ofEpochMilli(s.seen()).atZone(ZoneId.systemDefault())))
                    + (s.going() ? ". It is on the way there" : s.own() ? ". Of the trail it follows now, so it goes there by itself later" : "") + "\n\n";
            if (shown == SPLITS || text.length() + one.length() > 3800) break;
            text.append(one);
            shown++;
        }
        if (shown < all.size()) text.append("The closest ").append(shown).append(" of ").append(all.size()).append(". The website shows more.\n");
        if (shown > 0) text.append("`.pilot splits follow ").append(all.get(0).number()).append("` goes to the closest and follows it.");
        title(c, "Saved splits", Tone.INFO).description(text.toString());
    }

    private static final int MOMENTS = 10;
    private void moments(CommandContext c) {
        var all = pilot.moments();
        var text = new StringBuilder(all.isEmpty() ? "None is recorded." : "");
        for (var m : all.subList(0, Math.min(MOMENTS, all.size()))) {
            // Some of it comes from the server.
            String one = "**" + TIME.format(Instant.ofEpochMilli(m.time()).atZone(ZoneId.systemDefault())) + "** " + m.words().replaceAll("([*_`~|<>\\[\\]\\\\])", "\\\\$1") + "\n";
            if (text.length() + one.length() > 3800) break;
            text.append(one);
        }
        if (all.size() > MOMENTS) text.append("The last ").append(MOMENTS).append(" of ").append(all.size()).append(".");
        if (!pilot.recordsMoments()) text.append(all.isEmpty() ? " " : "\n").append("Recording is turned off.");
        title(c, "Bad moments", Tone.INFO).description(text.toString());
    }

    private interface Ask extends Function<com.mojang.brigadier.context.CommandContext<CommandContext>, Answer> { }

    private <B extends ArgumentBuilder<CommandContext, ?>> B answer(B node, Ask ask) {
        node.executes(c -> {
            say(c.getSource(), ask.apply(c));
            return OK;
        });
        return node;
    }

    /** All is null when nothing was said about land that is already searched. */
    private interface Search { Answer with(com.mojang.brigadier.context.CommandContext<CommandContext> c, Boolean all); }

    /** The same with one more word at the end: all also searches what is searched already, and skip leaves it out. */
    private <B extends ArgumentBuilder<CommandContext, ?>> B search(B node, Search ask) {
        answer(node, c -> ask.with(c, null));
        node.then(answer(literal("all"), c -> ask.with(c, true)));
        node.then(answer(literal("skip"), c -> ask.with(c, false)));
        return node;
    }

    private void say(CommandContext c, Answer a) {
        title(c, a.ok() ? "OK" : "That didn't work", a.ok() ? Tone.GOOD : Tone.PROBLEM).description(a.text());
    }

    private Embed title(CommandContext c, String title, Tone tone) {
        PilotState s = pilot.state();
        return c.getEmbed().title(Look.escape(s == null ? null : s.account()) + ": " + title).color(Look.color(tone));
    }

    private static com.zenith.command.brigadier.ZRequiredArgumentBuilder<CommandContext, Double> number(String name) { return argument(name, doubleArg()); }

    private com.zenith.command.brigadier.ZRequiredArgumentBuilder<CommandContext, Double> place(String name, Ask ask) { return answer(number(name), ask); }

    private com.zenith.command.brigadier.ZRequiredArgumentBuilder<CommandContext, Integer> gap(Ask ask) { return answer(argument("gap", integer(1, 256)), ask); }

    private static com.zenith.command.brigadier.ZRequiredArgumentBuilder<CommandContext, Integer> gap() { return argument("gap", integer(1, 256)); }

    private static ArgumentType<Integer> across() { return integer(128, 100_000); }

    private static double x(com.mojang.brigadier.context.CommandContext<CommandContext> c) { return getDouble(c, "x"); }
    private static double z(com.mojang.brigadier.context.CommandContext<CommandContext> c) { return getDouble(c, "z"); }

    /** Gap, length and direction. */
    private ArgumentBuilder<CommandContext, ?> lanes(boolean at) {
        var length = search(argument("length", integer(1, 100_000)), (c, all) -> lanes(c, at, getInteger(c, "length"), Float.NaN, all));
        DIRECTIONS.forEach((name, yaw) -> length.then(search(literal(name), (c, all) -> lanes(c, at, getInteger(c, "length"), yaw, all))));
        return search(gap(), (c, all) -> lanes(c, at, 0, Float.NaN, all)).then(length);
    }

    private Answer lanes(com.mojang.brigadier.context.CommandContext<CommandContext> c, boolean at, int length, float yaw, Boolean all) {
        return tasks.lanes(at ? x(c) : Double.NaN, at ? z(c) : Double.NaN, getInteger(c, "gap"), length, yaw, all);
    }

    private ArgumentBuilder<CommandContext, ?> corners(Search plain, Search withGap) {
        return number("x1").then(number("z1").then(number("x2").then(search(number("z2"), plain).then(search(gap(), withGap)))));
    }

    private Answer box(com.mojang.brigadier.context.CommandContext<CommandContext> c, int gap, Boolean all) {
        return tasks.box(getDouble(c, "x1"), getDouble(c, "z1"), getDouble(c, "x2"), getDouble(c, "z2"), gap, all);
    }

    private Answer estimate(com.mojang.brigadier.context.CommandContext<CommandContext> c, int gap, Boolean all) {
        var is = tasks.estimate(getDouble(c, "x1"), getDouble(c, "z1"), getDouble(c, "x2"), getDouble(c, "z2"), gap, all);
        return is.seconds().isEmpty() ? new Answer(false, "That can't be worked out. Is it inside the world?")
                : new Answer(true, is.left() > 0.999 ? "All of it is already searched." : "About " + Times.text(is.seconds().getAsLong()) + " of flying, without the way there."
                        + (is.left() < 0.01 ? "" : String.format(Locale.ROOT, " Land that is already searched is left out, %.0f%% of the way.", is.left() * 100)) + (is.reading() ? " It is still reading the map, so that can become less." : ""));
    }

    private void status(CommandContext c) {
        PilotState s = pilot.state();
        Embed e = title(c, s == null || !s.online() ? "Offline" : s.inQueue() ? "In the queue" : "Online", Tone.INFO);
        Look.status(e, s, tasks.describe());
        if (s != null && s.online() && !s.inQueue()) Look.picture(e, map, s.dimension(), s.x(), s.z(), ACROSS);
    }

    private void today(CommandContext c) {
        Diary.Day d = diary.today();
        if (d == null) say(c, new Answer(false, "Nothing is counted yet."));
        else Look.day(title(c, "Since " + TIME.format(Instant.ofEpochMilli(d.from()).atZone(ZoneId.systemDefault())), Tone.INFO), d, diary.found(d, System.currentTimeMillis()), pilot.state());
    }

    private void map(CommandContext c, int across) {
        PilotState s = pilot.state();
        if (s == null || !s.online() || s.inQueue()) say(c, new Answer(false, "The account isn't in the world now. Give X and Z."));
        else map(c, s.x(), s.z(), across);
    }

    private void map(CommandContext c, double x, double z, int across) {
        PilotState s = pilot.state();
        String dimension = s == null || !s.online() || s.inQueue() || s.dimension() == null ? "minecraft:overworld" : s.dimension();
        Embed e = title(c, "Map", Tone.INFO).description("Around " + Look.place(dimension, x, 0, z).replace(", Y 0", "") + ", " + across + " blocks across");
        if (!Look.picture(e, map, dimension, x, z, across)) say(c, new Answer(false, "Nothing is on the map there yet."));
    }

    private void finds(CommandContext c, int count) {
        List<Finds.Find> all = finds.all();
        StringBuilder text = new StringBuilder(all.isEmpty() ? "Nothing yet." : "");
        for (int i = all.size() - 1; i >= Math.max(0, all.size() - count); i--) {
            Finds.Find f = all.get(i);
            String line = "**" + f.title() + "**, " + (f.score() == 0 ? "" : "score " + f.score() + ", ") + TIME.format(Instant.ofEpochMilli(f.time()).atZone(ZoneId.systemDefault())) + "\n"
                    + Look.place(f.dimension(), f.x(), f.y(), f.z()).replace("\n", ", ") + "\n";
            if (text.length() + line.length() > 3900) break;
            text.append(line);
        }
        title(c, all.size() + (all.size() == 1 ? " find" : " finds"), Tone.INFO).description(text.toString());
    }

    /** Only counts what a trip would take. */
    private void nether(CommandContext c, double x, double z) {
        NetherTrip trip = NetherTrip.from(pilot.state(), pilot.items(), x, z, pilot.totemsNeeded(), pilot.minesEnderChests());
        if (trip == null) {
            title(c, "The account has to be in the overworld or the nether to work this out", Tone.WARNING);
            return;
        }
        StringBuilder text = new StringBuilder(String.format(Locale.ROOT, "%,.0f blocks. Usually about %s, or %s through the overworld. To be safe it counts with %s.", trip.blocks(), Times.text(trip.usualSeconds()), Times.text(trip.blocks() / tasks.pace()), Times.text(trip.seconds())));
        if (!trip.worth()) text.append(" That is too short to be worth it.");
        text.append(String.format(Locale.ROOT, "\nIts rockets and elytras are enough for about %,.0f blocks.\n", trip.reach()));
        for (NetherTrip.Need n : trip.needs()) {
            text.append(n.enough() ? "\n\u2705 " : "\n\u274c ").append(String.format(Locale.ROOT, "%s: needs %,d, has %,d", n.name(), n.need(), n.have())).append(n.more());
            if (!n.enough() && n.boxed() > 0) text.append(String.format(Locale.ROOT, " (%,d more in shulker boxes)", n.boxed()));
        }
        if (trip.noBlocks()) text.append("\n\nNO PLAIN BLOCKS: when the obsidian is gone down there, there is nothing left to build a way back with, and it only lands and logs out. Bring a stack of cobblestone or blackstone.");
        if (!trip.better().enough()) text.append(String.format(Locale.ROOT, "\n\nBetter with %d good elytras, with the one it wears. It has %d.", trip.better().need(), trip.better().have()));
        String why = pilot.refuseTrip(x, z);
        String but = pilot.warnTrip(x, z);
        if (but != null) text.append("\n\n\u26a0 ").append(but);
        text.append(String.format(Locale.ROOT, "\n\nThis only counts. What it needs is from a local test server, and more than it usually uses. \"Usually\" is from four trips on 2b2t, the longest %,d blocks. ", NetherTrip.LONGEST_TRIED)).append(why == null ? String.format(Locale.ROOT, "`.pilot goto %.0f %.0f nether` starts the trip.", x, z) : why);
        title(c, trip.enough() ? "It has enough for this trip" : "Something is missing for this trip", trip.enough() ? Tone.GOOD : Tone.WARNING).description(text.toString());
    }

    /** In the dimension the account is in, or else the overworld. */
    private void suggest(CommandContext c) {
        PilotState s = pilot.state();
        boolean here = s != null && s.online() && !s.inQueue() && s.dimension() != null;
        List<Leads.Lead> best = here ? leads.best(s.dimension(), s.x(), s.z(), SUGGESTIONS) : leads.best("minecraft:overworld", Double.NaN, Double.NaN, SUGGESTIONS);
        StringBuilder text = new StringBuilder();
        for (Leads.Lead l : best) {
            text.append("**").append(l.kind().title).append("**, ").append(l.good() ? "good" : "maybe").append("\n")
                    .append(Look.place(l.dimension(), l.x(), 0, l.z()).replace(", Y 0", "").replace("\n", ", "));
            if (Double.isFinite(l.away())) text.append(String.format(Locale.ROOT, ", %,.0f blocks away", l.away()));
            text.append("\n").append(l.why()).append("\n");
            if (Float.isFinite(l.yaw())) text.append(String.format(Locale.ROOT, "`.pilot trail %d %d %d` follows it\n", l.x(), l.z(), Math.round(l.yaw())));
        }
        if (best.isEmpty()) text.append(leads.ready() ? "Nothing worth searching on the map yet." : "Still looking through the map. Try again in a few minutes.");
        title(c, "Where to search", Tone.INFO).description(text.toString());
    }
}
