package dev.chxis.zenithpilot.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.chxis.zenithpilot.core.Choice;
import dev.chxis.zenithpilot.core.Finds;
import dev.chxis.zenithpilot.core.Followed;
import dev.chxis.zenithpilot.core.Leads;
import dev.chxis.zenithpilot.core.Item;
import dev.chxis.zenithpilot.core.Job;
import dev.chxis.zenithpilot.core.LikelyTrails;
import dev.chxis.zenithpilot.core.NetherTrip;
import dev.chxis.zenithpilot.core.Pilot;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.Tasks;
import dev.chxis.zenithpilot.core.Way;
import dev.chxis.zenithpilot.nether.LandMemory;
import dev.chxis.zenithpilot.task.Diary;
import dev.chxis.zenithpilot.task.Takes;
import dev.chxis.zenithpilot.world.Portals;
import dev.chxis.zenithpilot.world.SavedWorldMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.IntToLongFunction;
import java.util.zip.CRC32;

/** The owner's website. Everything but the empty page itself needs a login. */
public final class WebSite {
    private static final Logger LOG = LoggerFactory.getLogger("ZenithPilot");
    private static final int THREADS = 6, MOST_BYTES = 4096, PLAN = 400, FINDS = 1000, TILES = 5000, LEADS = 30, SPLITS = 200, LIKELY = 3000, PORTALS = 6000, ROWS = 6000;
    private static final double EDGE = 30_000_000;
    private static final List<String> DIMENSIONS = List.of("overworld", "the_nether", "the_end");
    private static final Map<String, String> FILES = Map.of("/", "index.html", "/app.js", "app.js", "/items.js", "items.js", "/map.js", "map.js", "/marks.js", "marks.js", "/style.css", "style.css", "/items.css", "items.css", "/icon.svg", "icon.svg");

    private record Page(byte[] bytes, String type) { }

    /** Something the visitor did wrong, told to them as it is. */
    private static final class Refused extends RuntimeException {
        final int code;
        Refused(int code, String text) {
            super(text, null, false, false);
            this.code = code;
        }
    }

    private final WebSettings settings;
    private final Pilot pilot;
    private final Tasks tasks;
    private final Finds finds;
    private final SavedWorldMap map;
    private final IntToLongFunction queueSeconds;
    private final Logins logins;
    private final Inventory inventory;
    private final Map<String, Page> pages = new HashMap<>();
    private volatile MapLinkDoor mapLink;
    private volatile Leads leads;
    private volatile LikelyTrails likely;
    private volatile Diary diary;
    private volatile Portals portals;
    private volatile LandMemory netherLand;
    private final Object drawing = new Object();
    private HttpServer server;
    private ExecutorService threads;

    /** @param queueSeconds from a place in the queue to the time left, or less than 0 when that isn't known */
    public WebSite(WebSettings settings, Pilot pilot, Tasks tasks, Finds finds, SavedWorldMap map, IntToLongFunction queueSeconds) throws IOException {
        this.settings = settings;
        this.pilot = pilot;
        this.tasks = tasks;
        this.finds = finds;
        this.map = map;
        this.queueSeconds = queueSeconds;
        inventory = new Inventory(settings.folder);
        logins = new Logins(settings::passwordHash, System::currentTimeMillis);
        for (var file : FILES.entrySet()) {
            String name = file.getValue();
            try (InputStream in = WebSite.class.getResourceAsStream("/zenith-pilot-web/" + name)) {
                if (in == null) throw new IOException("The plugin has no " + name);
                pages.put(file.getKey(), new Page(in.readAllBytes(), type(name)));
            }
        }
    }

    /** Lets the owner's computer fetch the chunks for its Xaero map. */
    public void open(MapLinkDoor door) { mapLink = door; }

    /** Shows where it's worth searching. */
    public void suggest(Leads from) { leads = from; }
    /** Shows where trails likely run between the flights. */
    public void foresee(LikelyTrails from) { likely = from; }
    public void count(Diary from) { diary = from; }
    public void show(Portals from) { portals = from; }
    public void show(LandMemory from) { netherLand = from; }

    private static String type(String name) {
        return switch (name.substring(name.lastIndexOf('.'))) {
            case ".html" -> "text/html; charset=utf-8";
            case ".js" -> "text/javascript; charset=utf-8";
            case ".css" -> "text/css; charset=utf-8";
            default -> "image/svg+xml";
        };
    }

    public synchronized void start() throws IOException {
        if (server != null) return;
        // Seconds. Without these a visitor who sends nothing holds a thread for ever.
        limit("sun.net.httpserver.maxReqTime", "20");
        limit("sun.net.httpserver.maxRspTime", "60");
        limit("jdk.httpserver.maxConnections", "200");
        // Else the second half of an answer can wait 40 ms for the first half to be confirmed.
        limit("sun.net.httpserver.nodelay", "true");
        var at = new InetSocketAddress(settings.address, settings.port);
        if (at.isUnresolved()) throw new IOException("The website's address " + settings.address + " doesn't exist");
        server = HttpServer.create(at, 50);
        threads = Executors.newFixedThreadPool(THREADS, r -> {
            Thread thread = new Thread(r, "ZenithPilot website");
            thread.setDaemon(true);
            return thread;
        });
        server.setExecutor(threads);
        server.createContext("/", this::handle);
        server.start();
        LOG.info("Website on http://{}:{}", settings.address, port());
        if (Files.exists(settings.folder.resolve(WebSettings.PASSWORD_FILE))) {
            LOG.info("The website's password is in {}, until the first login", settings.folder.resolve(WebSettings.PASSWORD_FILE));
        }
    }

    private static void limit(String name, String value) {
        if (System.getProperty(name) == null) System.setProperty(name, value);
    }

    public synchronized void stop() {
        if (server == null) return;
        server.stop(0);
        threads.shutdownNow();
        try {
            threads.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        server = null;
    }

    synchronized int port() { return server.getAddress().getPort(); }

    private void handle(HttpExchange exchange) {
        try (exchange) {
            var headers = exchange.getResponseHeaders();
            headers.set("Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' blob:; connect-src 'self'; "
                + "base-uri 'none'; form-action 'none'; frame-ancestors 'none'");
            headers.set("X-Content-Type-Options", "nosniff");
            headers.set("X-Frame-Options", "DENY");
            headers.set("Referrer-Policy", "no-referrer");
            headers.set("Cross-Origin-Resource-Policy", "same-origin");
            headers.set("Cache-Control", "no-store");
            try {
                answer(exchange);
            } catch (Refused e) {
                json(exchange, e.code, said(false, e.getMessage()));
            } catch (JacksonException e) {
                json(exchange, 400, said(false, "That wasn't understood."));
            } catch (RuntimeException e) {
                LOG.error("The website had a problem", e);
                json(exchange, 500, said(false, "Something went wrong. The log says more."));
            }
        } catch (IOException e) {
            // The visitor left.
        }
    }

    private void answer(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath(), method = exchange.getRequestMethod();
        if (path == null) throw new Refused(404, "There is nothing here.");
        boolean post = method.equals("POST");
        if (!post && !method.equals("GET")) throw new Refused(405, "Only GET and POST work here.");
        if (post) checkOrigin(exchange);

        Page page = pages.get(path);
        if (page != null && !post) {
            exchange.getResponseHeaders().set("Cache-Control", "no-cache");
            send(exchange, page.type(), page.bytes());
            return;
        }
        if (path.equals("/api/login") && post) {
            login(exchange);
            return;
        }
        if (path.equals(MapLinkDoor.PATH) && !post) {
            MapLinkDoor door = mapLink;
            if (door == null || !door.opens(exchange)) throw new Refused(401, "This needs its own token.");
            door.answer(exchange, query(exchange).getOrDefault("since", ""));
            return;
        }
        String cookie = cookie(exchange);
        if (!logins.isOpen(cookie)) throw new Refused(401, "Log in first.");

        if (path.startsWith("/tile/") && !post) tile(exchange, path);
        else if (path.startsWith(Inventory.PATH) && !post) {
            if (!inventory.picture(exchange, path.substring(Inventory.PATH.length()), query(exchange).get("v"))) throw new Refused(404, "There is nothing here.");
        }
        else if (post) switch (path) {
            case "/api/logout" -> {
                logins.close(cookie);
                setCookie(exchange, "", 0);
                exchange.getResponseHeaders().set("Clear-Site-Data", "\"cache\"");
                json(exchange, 200, named().put("ok", true).put("text", "Logged out of the website."));
            }
            case "/api/do" -> {
                Tasks.Answer answer = act(body(exchange));
                json(exchange, 200, named().put("ok", answer.ok()).put("text", answer.text()));
            }
            default -> throw new Refused(404, "There is nothing here.");
        }
        else switch (path) {
            case "/api/state" -> json(exchange, 200, state());
            case "/api/items" -> json(exchange, 200, inventory.list(named(), pilot.items(), pilot.heldSlot()));
            case "/api/plan" -> json(exchange, 200, plan());
            case "/api/today" -> json(exchange, 200, today());
            case "/api/days" -> json(exchange, 200, days());
            case "/api/finds" -> json(exchange, 200, finds());
            case "/api/splits" -> json(exchange, 200, splits());
            case "/api/leads" -> json(exchange, 200, leads(query(exchange)));
            case "/api/likely" -> json(exchange, 200, likely(query(exchange)));
            case "/api/portals" -> json(exchange, 200, portals(query(exchange)));
            case "/api/trails" -> json(exchange, 200, trails(query(exchange)));
            case "/api/remembered" -> json(exchange, 200, remembered(query(exchange)));
            case "/api/route" -> json(exchange, 200, route(query(exchange)));
            case "/api/tiles" -> json(exchange, 200, tiles(query(exchange)));
            case "/api/estimate" -> json(exchange, 200, estimate(query(exchange)));
            case "/api/travel" -> json(exchange, 200, travel(query(exchange)));
            default -> throw new Refused(404, "There is nothing here.");
        }
    }

    // Safety

    /** Other sites can make a browser send a request here, but not with this header, and the browser says where it's from. */
    private static void checkOrigin(HttpExchange exchange) {
        var headers = exchange.getRequestHeaders();
        String origin = headers.getFirst("Origin"), from = headers.getFirst("Sec-Fetch-Site");
        boolean ok = "1".equals(headers.getFirst("X-Zenith-Pilot")) && (from == null || from.equals("same-origin"));
        if (origin != null) {
            try {
                ok &= String.valueOf(URI.create(origin).getAuthority()).equalsIgnoreCase(headers.getFirst("Host"));
            } catch (IllegalArgumentException e) {
                ok = false;
            }
        }
        if (!ok) throw new Refused(403, "This has to come from the website itself.");
    }

    private void login(HttpExchange exchange) throws IOException {
        String password = body(exchange).path("password").asString("");
        String address = exchange.getRemoteAddress().getAddress().getHostAddress();
        switch (logins.check(password, address)) {
            case WAIT -> throw new Refused(429, "Too many tries. Wait 15 minutes.");
            case WRONG -> {
                LOG.warn("Wrong website password from {}", address);
                throw new Refused(401, "Wrong password.");
            }
            case OK -> {
                setCookie(exchange, logins.open(), Logins.LASTS / 1000);
                boolean first = settings.forgetPassword();
                LOG.info("Website login from {}", address);
                json(exchange, 200, named().put("ok", true).put("text", first ? "The password file on the server is now deleted, so save the password." : ""));
            }
        }
    }

    /** Cookies are shared by all ports of a machine, so each account's website has its own name for it. */
    private String cookieName() { return "zenith_pilot_" + port(); }

    private void setCookie(HttpExchange exchange, String value, long seconds) {
        exchange.getResponseHeaders().add("Set-Cookie", cookieName() + "=" + value + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=" + seconds
            + (settings.https ? "; Secure" : ""));
    }

    private String cookie(HttpExchange exchange) {
        for (String line : exchange.getRequestHeaders().getOrDefault("Cookie", List.of())) for (String one : line.split(";")) {
            String[] parts = one.trim().split("=", 2);
            if (parts.length == 2 && parts[0].equals(cookieName())) return parts[1];
        }
        return null;
    }

    private static JsonNode body(HttpExchange exchange) throws IOException {
        byte[] bytes = exchange.getRequestBody().readNBytes(MOST_BYTES + 1);
        if (bytes.length > MOST_BYTES) throw new Refused(413, "That was too long.");
        JsonNode all = WebSettings.JSON.readTree(bytes);
        if (all == null || !all.isObject()) throw new Refused(400, "That wasn't understood.");
        return all;
    }

    private static Map<String, String> query(HttpExchange exchange) {
        String raw = exchange.getRequestURI().getRawQuery();
        var all = new HashMap<String, String>();
        if (raw != null) for (String one : raw.split("&")) {
            int at = one.indexOf('=');
            if (at > 0) all.put(one.substring(0, at), one.substring(at + 1));
        }
        return all;
    }

    // What can be asked

    private Tasks.Answer act(JsonNode b) {
        return switch (b.path("do").asString("")) {
            case "fly" -> fly(b);
            case "spiral" -> tasks.spiral(orHere(b, "x"), orHere(b, "z"), gap(b), all(b));
            case "lanes" -> tasks.lanes(orHere(b, "x"), orHere(b, "z"), gap(b), (int) number(b, "length", 1, 100_000), (float) number(b, "yaw", -360, 360), all(b));
            case "box" -> tasks.box(place(b, "x1"), place(b, "z1"), place(b, "x2"), place(b, "z2"), gap(b), all(b));
            case "trail" -> b.has("x") || b.has("z") ? tasks.trail(place(b, "x"), place(b, "z"), (float) number(b, "yaw", -360, 360)) : tasks.trail();
            case "gap" -> tasks.gap(gap(b));
            case "continue" -> tasks.goOnWith((long) number(b, "at", 1, 1L << 53));
            case "split" -> tasks.followSplit((int) number(b, "number", 1, Integer.MAX_VALUE));
            case "hide" -> suggestions().hide(b.path("id").asString(""));
            case "show-hidden" -> suggestions().showHidden();
            case "stop-trip" -> pilot.stopTrip();
            case "swap" -> pilot.saveElytra(on(b));
            case "circle" -> tasks.circleFinds(on(b));
            case "discord-from" -> tasks.discordFrom((int) number(b, "score", 0, 100));
            case "airplace" -> pilot.airPortals(on(b));
            case "remember" -> pilot.rememberNether(on(b));
            case "moments" -> pilot.recordMoments(on(b));
            case "skip" -> tasks.skip(on(b));
            case "skip-now" -> tasks.skipNow(on(b));
            case "searched-for" -> tasks.searchedFor((int) number(b, "months", 0, 120));
            case "nether-from" -> tasks.netherFrom((int) number(b, "blocks", 0, EDGE * 2));
            case "height" -> tasks.height((int) number(b, "y", -64, 1000));
            case "pause" -> tasks.pause();
            case "resume" -> tasks.resume();
            case "logout" -> tasks.logOut();
            case "start" -> tasks.start();
            default -> throw new Refused(400, "That isn't something it can do.");
        };
    }

    private Tasks.Answer fly(JsonNode b) {
        double x = place(b, "x"), z = place(b, "z");
        var there = new Tasks.There(after(b), b.has("gap") ? gap(b) : 0, b.has("length") ? (int) number(b, "length", 1, 100_000) : 0, b.has("yaw") ? (float) number(b, "yaw", -360, 360) : Float.NaN, all(b));
        return switch (b.path("by").asString("overworld")) {
            // The card said which way, so that it can't become another one between that and Start.
            case "auto" -> tasks.travel(x, z, there, switch (b.path("expect").asString("")) {
                case "nether" -> true;
                case "overworld" -> false;
                default -> throw new Refused(400, "It doesn't know that way.");
            });
            case "overworld" -> tasks.flyTo(x, z, there);
            case "nether" -> tasks.goThroughNether(x, z, there);
            default -> throw new Refused(400, "It doesn't know that way.");
        };
    }

    private static Tasks.After after(JsonNode b) {
        try {
            return Tasks.After.valueOf(b.path("after").asString("CIRCLE"));
        } catch (IllegalArgumentException e) {
            throw new Refused(400, "It doesn't know what to do after that.");
        }
    }

    private static boolean on(JsonNode b) {
        if (!b.path("on").isBoolean()) throw new Refused(400, "It has to be on or off.");
        return b.path("on").asBoolean();
    }

    /** Whether to search what is searched already, or null for the usual. */
    private static Boolean all(JsonNode b) {
        if (!b.has("all")) return null;
        if (!b.path("all").isBoolean()) throw new Refused(400, "All has to be true or false.");
        return b.path("all").asBoolean();
    }

    /** 0 lets the pilot choose. */
    private static int gap(JsonNode b) { return (int) number(b, "gap", 0, 1000); }
    private static double place(JsonNode b, String name) { return number(b, name, -EDGE, EDGE); }
    /** NaN means where the account is. Both have to be left out for that. */
    private static double orHere(JsonNode b, String name) { return b.has("x") || b.has("z") ? place(b, name) : Double.NaN; }

    private static double number(JsonNode b, String name, double least, double most) {
        JsonNode value = b.path(name);
        return checked(name, value.isNumber() ? value.asDouble() : Double.NaN, least, most);
    }

    private static double number(Map<String, String> query, String name, double least, double most) {
        try {
            return checked(name, Double.parseDouble(query.getOrDefault(name, "")), least, most);
        } catch (NumberFormatException e) {
            throw new Refused(400, name + " has to be a number.");
        }
    }

    private static double checked(String name, double value, double least, double most) {
        if (value >= least && value <= most) return value;
        throw new Refused(400, name + " has to be a number from " + (long) least + " to " + (long) most + ".");
    }

    private ObjectNode state() {
        PilotState s = pilot.state();
        ObjectNode out = named();
        if (s == null) return out.put("known", false);
        out.put("known", true).put("online", s.online()).put("inQueue", s.inQueue()).put("queuePosition", s.queuePosition());
        long wait = s.inQueue() && s.queuePosition() > 0 ? queueSeconds.applyAsLong(s.queuePosition()) : -1;
        out.put("queueSeconds", wait).put("playerInControl", s.playerInControl()).put("gliding", s.gliding()).put("paused", s.paused());
        out.put("dimension", SavedWorldMap.dimension(s.dimension()));
        put(out, "x", s.x());
        put(out, "y", s.y());
        put(out, "z", s.z());
        put(out, "yaw", s.yaw());
        put(out, "speed", s.blocksPerSecond());
        put(out, "health", s.health());
        out.put("food", s.food()).put("elytras", s.goodElytras()).put("elytraDurability", s.elytraDurability()).put("rockets", s.rockets()).put("totems", s.totems());
        out.put("doing", s.doing()).put("warning", s.warning());
        Tasks.Goal goal = tasks.goal();
        if (goal != null) {
            ObjectNode to = out.putObject("goal").put("dimension", SavedWorldMap.dimension(goal.dimension())).put("there", goal.there());
            put(to, "x", goal.x());
            put(to, "z", goal.z());
            put(to, "blocks", goal.blocks());
            put(to, "seconds", goal.seconds());
        }
        job(out, s);
        kept(out);
        out.put("trip", pilot.trip()).put("tripInNether", pilot.inTheNether()).put("swap", pilot.savesElytra()).put("airplace", pilot.airPortals()).put("remember", pilot.remembersNether());
        var bad = pilot.moments();
        out.put("moments", pilot.recordsMoments()).put("badMoments", bad.size());
        if (!bad.isEmpty()) out.putObject("lastBad").put("time", bad.getFirst().time()).put("text", bad.getFirst().words());
        out.put("circle", tasks.circlesFinds()).put("round", tasks.round()).put("discordFrom", tasks.discordFrom());
        out.put("netherFrom", tasks.netherFrom()).put("skip", tasks.skips()).put("searchedFor", tasks.searchedFor());
        out.put("mapMegabytes", map.megabytes()).put("mapFull", map.isFull());
        List<Finds.Find> all = finds.all();
        out.put("finds", all.size()).put("lastFind", all.isEmpty() ? 0 : all.getLast().time()).put("findsStamp", Integer.toHexString(all.hashCode()));
        var others = out.putArray("accounts");
        for (WebSettings.Account a : settings.accounts) others.addObject().put("name", a.name()).put("address", a.address());
        return out;
    }

    /** What it was told to do and how far that is. Its shape comes with the plan. */
    private void job(ObjectNode state, PilotState s) {
        state.put("loggedOut", tasks.isLoggedOut()).put("backAt", tasks.isLoggedOut() ? tasks.backAt() : 0);
        Job job = tasks.job();
        if (job == null) return;
        String where = job.kind() == Job.Kind.NONE ? null : SavedWorldMap.dimension(tasks.planDimension());
        ObjectNode out = state.putObject("job").put("kind", job.kind().name()).put("dimension", where).put("arriving", job.arriving()).put("since", tasks.jobSince());
        if (job.back() != null) pair(out.putObject("back"), job.back());
        Job.Lines l = job.lines();
        if (l != null) {
            out.put("gap", l.gap()).put("lane", l.lane()).put("done", l.done()).put("besideBox", l.after()).put("skips", l.skips()).put("over", l.over());
            put(out, "length", l.length());
            put(out, "across", l.across());
            boolean here = s.online() && !s.inQueue() && where != null && where.equals(SavedWorldMap.dimension(s.dimension()));
            times(out, l.times(), here && !s.paused() && !s.playerInControl() && pilot.trip() == null);
            put(out, "out", here && job.kind() == Job.Kind.SPIRAL ? Math.hypot(s.x() - l.x(), s.z() - l.z()) : Double.NaN);
            Job.Box b = l.box();
            if (b != null) {
                out.put("lanes", b.lanes());
                put(out, "width", b.width());
                put(out, "depth", b.depth());
                // Rounded down, so it doesn't say 100 before the end.
                put(out, "percent", Math.floor(b.share() * 1000) / 10);
                put(out, "seconds", b.seconds());
            }
        }
        Job.Trail t = job.trail();
        if (t != null) {
            out.put("doing", t.doing()).put("splits", t.splits());
            put(out, "followed", t.followed());
            if (t.at() != null) pair(out.putObject("at"), t.at());
        }
    }

    /** What something else replaced, to go on with. */
    private void kept(ObjectNode state) {
        state.put("keepsThis", tasks.keepsThis());
        var all = state.putArray("kept");
        for (Tasks.Kept k : tasks.kept()) {
            ObjectNode one = all.addObject().put("at", k.at()).put("dimension", SavedWorldMap.dimension(k.dimension())).put("text", k.text()).put("nether", k.nether());
            put(one, "x", k.x());
            put(one, "z", k.z());
            put(one, "blocks", k.blocks());
            put(one, "seconds", k.seconds());
        }
    }

    /** @param on it is flying this now. Otherwise nothing is left of a line, only how long one takes */
    private static void times(ObjectNode job, Job.Times t, boolean on) {
        if (t == null) return;
        ObjectNode out = job.putObject("times").put("on", on).put("turning", t.turning());
        put(out, "line", on ? t.line() : Double.NaN);
        put(out, "lane", t.lane());
        put(out, "round", t.round());
        put(out, "roundLeft", on ? t.roundLeft() : Double.NaN);
        put(out, "nextRound", t.nextRound());
        put(out, "reach", t.reach());
        put(out, "reachIn", on ? t.reachIn() : Double.NaN);
        put(out, "flown", t.flown());
        put(out, "chunks", t.chunks());
        put(out, "anHour", t.anHour());
    }

    private static void pair(ObjectNode out, double[] place) {
        put(out, "x", place[0]);
        put(out, "z", place[1]);
    }

    /** Whole blocks, and only what is a number. */
    private static void points(ArrayNode out, double[] pairs) {
        for (int i = 0; i + 1 < pairs.length; i += 2) if (Double.isFinite(pairs[i]) && Double.isFinite(pairs[i + 1])) out.add(Math.round(pairs[i])).add(Math.round(pairs[i + 1]));
    }

    /** JSON has no word for NaN. */
    static void put(ObjectNode out, String name, double value) {
        if (Double.isFinite(value)) out.put(name, Math.round(value * 100) / 100.0);
        else out.putNull(name);
    }

    private ObjectNode plan() {
        ObjectNode out = named();
        PilotState s = pilot.state();
        String where = tasks.planDimension() != null ? tasks.planDimension() : s == null ? null : s.dimension();
        out.put("dimension", where == null ? null : SavedWorldMap.dimension(where));
        var line = out.putArray("line");
        double[] points = tasks.plan(PLAN);
        if (points != null) points(line, points);
        Job job = tasks.job();
        if (job == null) return out;
        ObjectNode shape = out.putObject("job");
        Job.Shape is = job.shape();
        points(shape.putArray("outline"), is.outline() == null ? new double[0] : is.outline());
        var searched = shape.putArray("searched");
        for (double[] one : is.searched()) points(searched.addArray(), one);
        var path = shape.putArray("path");
        for (double[] one : is.path()) points(path.addArray(), one);
        points(shape.putArray("splits"), is.splits());
        return out;
    }

    private ObjectNode finds() {
        ObjectNode out = named();
        var list = out.putArray("finds");
        List<Finds.Find> all = finds.all();
        for (Finds.Find f : all.subList(Math.max(0, all.size() - FINDS), all.size())) {
            list.addObject().put("time", f.time()).put("dimension", SavedWorldMap.dimension(f.dimension())).put("x", f.x()).put("y", f.y()).put("z", f.z())
                .put("title", f.title()).put("why", f.why()).put("big", f.big()).put("score", f.score());
        }
        return out;
    }

    /** The closest ones. */
    private ObjectNode splits() {
        List<Tasks.Split> all = tasks.splits();
        ObjectNode out = named().put("all", all.size());
        var list = out.putArray("splits");
        for (Tasks.Split s : all.subList(0, Math.min(SPLITS, all.size()))) {
            ObjectNode one = list.addObject().put("number", s.number()).put("left", s.left()).put("dimension", SavedWorldMap.dimension(s.dimension())).put("seen", s.seen()).put("own", s.own()).put("going", s.going());
            put(one, "x", s.x());
            put(one, "z", s.z());
            put(one, "yaw", s.yaw());
            put(one, "blocks", s.blocks());
            put(one, "seconds", s.seconds());
        }
        return out;
    }

    private Leads suggestions() {
        Leads from = leads;
        if (from == null) throw new Refused(404, "There are no suggestions here.");
        return from;
    }

    private ObjectNode leads(Map<String, String> q) {
        String dimension = dimension(q.getOrDefault("dimension", ""));
        Leads from = suggestions();
        PilotState s = pilot.state();
        boolean here = s != null && s.online() && !s.inQueue() && dimension.equals(SavedWorldMap.dimension(s.dimension()));
        ObjectNode out = named().put("dimension", dimension).put("ready", from.ready()).put("hidden", from.hidden());
        var list = out.putArray("leads");
        for (Leads.Lead l : from.best(dimension, here ? s.x() : Double.NaN, here ? s.z() : Double.NaN, LEADS)) {
            ObjectNode one = list.addObject().put("id", l.id()).put("title", l.kind().title).put("x", l.x()).put("z", l.z()).put("good", l.good()).put("why", l.why());
            put(one, "yaw", l.yaw());
            put(one, "away", l.away());
        }
        return out;
    }

    /** The lines through a box as x1, z1, x2, z2 and what kind it is. */
    private ObjectNode likely(Map<String, String> q) {
        LikelyTrails from = likely;
        if (from == null) throw new Refused(404, "There are no likely trails here.");
        String dimension = dimension(q.get("dimension"));
        ObjectNode out = named().put("dimension", dimension).put("ready", from.ready());
        var list = out.putArray("trails");
        for (LikelyTrails.Piece p : from.in(dimension, number(q, "x1", -EDGE * 2, EDGE * 2), number(q, "z1", -EDGE * 2, EDGE * 2),
                number(q, "x2", -EDGE * 2, EDGE * 2), number(q, "z2", -EDGE * 2, EDGE * 2), number(q, "shortest", 0, EDGE), LIKELY)) {
            list.addArray().add(p.x1()).add(p.z1()).add(p.x2()).add(p.z2()).add(p.kind().name());
        }
        return out;
    }

    /** The nether portals in a box, one after the other as chunk x, chunk z and the second it was first seen. */
    private ObjectNode portals(Map<String, String> q) {
        Portals from = portals;
        if (from == null) throw new Refused(404, "There are no portals here.");
        String dimension = dimension(q.getOrDefault("dimension", ""));
        ObjectNode out = named().put("dimension", dimension);
        var list = out.putArray("portals");
        for (Portals.Portal p : from.in(dimension, number(q, "x1", -EDGE * 2, EDGE * 2), number(q, "z1", -EDGE * 2, EDGE * 2),
                number(q, "x2", -EDGE * 2, EDGE * 2), number(q, "z2", -EDGE * 2, EDGE * 2), number(q, "apart", 0, EDGE), PORTALS)) {
            list.add(p.x()).add(p.z()).add(p.seen());
        }
        return out;
    }

    /** The trails it followed in a box, and what is still open there. */
    private ObjectNode trails(Map<String, String> q) {
        String dimension = dimension(q.getOrDefault("dimension", ""));
        var box = new TrailLayer.Box(number(q, "x1", -EDGE * 2, EDGE * 2), number(q, "z1", -EDGE * 2, EDGE * 2), number(q, "x2", -EDGE * 2, EDGE * 2), number(q, "z2", -EDGE * 2, EDGE * 2));
        double step = number(q, "step", 0, EDGE);
        var layer = new TrailLayer(dimension, box, step);
        ObjectNode out = named().put("dimension", dimension);
        List<Followed> all = tasks.followed();
        layer.lines(out.putArray("lines"), all);
        layer.marks(out.putArray("marks"), all, tasks.splits(), portals);
        return out;
    }

    /** The land it remembers for flying through the nether: how many chunks wide a square is, and rows of them as x, z and how many. */
    private ObjectNode remembered(Map<String, String> q) {
        LandMemory from = netherLand;
        if (from == null) throw new Refused(404, "No nether land is remembered here.");
        var found = from.rows(number(q, "x1", -EDGE * 2, EDGE * 2), number(q, "z1", -EDGE * 2, EDGE * 2), number(q, "x2", -EDGE * 2, EDGE * 2),
            number(q, "z2", -EDGE * 2, EDGE * 2), number(q, "apart", 0, EDGE), ROWS);
        ObjectNode out = named().put("chunks", found.chunks());
        var rows = out.putArray("rows");
        for (int n : found.rows()) rows.add(n);
        return out;
    }

    private ObjectNode route(Map<String, String> q) {
        ObjectNode out = named();
        String dimension = dimension(q.get("dimension"));
        var lines = out.put("dimension", dimension).putArray("lines");
        for (int[] line : map.route(dimension, number(q, "x1", -EDGE * 2, EDGE * 2), number(q, "z1", -EDGE * 2, EDGE * 2),
                number(q, "x2", -EDGE * 2, EDGE * 2), number(q, "z2", -EDGE * 2, EDGE * 2), number(q, "step", 0, EDGE))) {
            var to = lines.addArray();
            for (int v : line) to.add(v);
        }
        return out;
    }

    /** Which tiles there are in a part of the map, as x, z and a stamp that belongs in the tile's address as v. */
    private ObjectNode tiles(Map<String, String> q) {
        String dimension = dimension(q.get("dimension"));
        int level = (int) number(q, "level", SavedWorldMap.FIRST_LEVEL, SavedWorldMap.LAST_LEVEL);
        int x1 = (int) number(q, "x1", -EDGE, EDGE), z1 = (int) number(q, "z1", -EDGE, EDGE), x2 = (int) number(q, "x2", -EDGE, EDGE), z2 = (int) number(q, "z2", -EDGE, EDGE);
        if (x2 >= x1 && z2 >= z1 && (x2 - x1 + 1L) * (z2 - z1 + 1L) > TILES) throw new Refused(400, "That is too much of the map at once.");
        ObjectNode out = named();
        var list = out.putArray("tiles");
        for (int z = z1; z <= z2; z++) for (int x = x1; x <= x2; x++) {
            String stamp = map.stamp(dimension, level, x, z);
            if (stamp != null) list.add(x).add(z).add(stamp);
        }
        return out;
    }

    private ObjectNode estimate(Map<String, String> q) {
        var is = tasks.estimate(number(q, "x1", -EDGE, EDGE), number(q, "z1", -EDGE, EDGE), number(q, "x2", -EDGE, EDGE), number(q, "z2", -EDGE, EDGE),
            (int) number(q, "gap", 0, 1000), q.containsKey("all") ? q.get("all").equals("true") : null);
        OptionalLong seconds = is.seconds();
        ObjectNode out = named().put("reading", is.reading());
        put(out, "left", is.left());
        if (seconds.isPresent()) out.put("seconds", seconds.getAsLong());
        else out.putNull("seconds");
        List<Item> items = pilot.items();
        Way way = seconds.isPresent() ? Way.of(pilot.state(), items, seconds.getAsLong() * tasks.pace(), tasks.pace(), pilot.savesElytra()) : null;
        if (way != null) {
            out.put("text", Takes.line(way, items, pilot.savesElytra()));
            needs(out, way.needs());
        }
        return out;
    }

    private ObjectNode today() {
        Diary.Day d = diary == null ? null : diary.today();
        ObjectNode out = named().put("known", d != null);
        if (d == null) return out;
        out.put("from", d.from()).put("seconds", d.seconds()).put("blocks", Math.round(d.blocks())).put("wear", d.wear()).put("elytras", d.elytras())
            .put("rockets", d.rockets()).put("left", d.left()).put("finds", diary.found(d, System.currentTimeMillis()));
        Diary.lasts(d, pilot.state()).ifPresent(s -> out.put("lasts", Math.round(s)));
        return out;
    }

    /** The days before today, newest first. */
    private ObjectNode days() {
        ObjectNode out = named();
        var list = out.putArray("days");
        if (diary != null) for (Diary.Past p : diary.before()) list.addObject().put("from", p.day().from()).put("blocks", Math.round(p.day().blocks())).put("finds", p.finds())
            .put("elytras", p.day().elytras()).put("rockets", p.day().rockets());
        return out;
    }

    /** What going to a place in the overworld takes, both ways, next to what the account has. Nothing flies. */
    private ObjectNode travel(Map<String, String> q) {
        double x = number(q, "x", -EDGE, EDGE), z = number(q, "z", -EDGE, EDGE);
        PilotState s = pilot.state();
        List<Item> items = pilot.items();
        Way way = Way.from(s, items, x, z, tasks.pace(), pilot.savesElytra());
        NetherTrip trip = NetherTrip.from(s, items, x, z, pilot.totemsNeeded(), pilot.minesEnderChests());
        ObjectNode out = named();
        Choice choice = tasks.choose(x, z);
        out.putObject("auto").put("by", choice.nether() ? "nether" : "overworld").put("why", choice.why());
        ObjectNode over = out.putObject("overworld").put("known", way != null);
        if (way != null) {
            over.put("blocks", Math.round(way.blocks())).put("seconds", Math.round(way.seconds())).put("text", Takes.line(way, items, pilot.savesElytra())).put("enough", way.enough());
            needs(over, way.needs());
        }
        ObjectNode nether = out.putObject("nether").put("known", trip != null).put("refused", pilot.refuseTrip(x, z));
        if (trip != null) {
            nether.put("blocks", Math.round(trip.blocks())).put("seconds", Math.round(trip.usualSeconds())).put("text", Takes.line(trip, items, pilot.savesElytra())).put("enough", trip.enough())
                .put("tried", NetherTrip.LONGEST_TRIED).put("noBlocks", trip.noBlocks());
            needs(nether, trip.needs());
            if (way != null) synchronized (drawing) { // it reads the map from the disk
                nether.put("careful", pilot.warnTrip(x, z));
            }
        }
        return out;
    }

    private static void needs(ObjectNode out, List<NetherTrip.Need> needs) {
        var list = out.putArray("needs");
        for (NetherTrip.Need n : needs) list.addObject().put("name", n.name()).put("need", n.need()).put("have", n.have()).put("boxed", n.boxed()).put("enough", n.enough()).put("chests", n.chests()).put("mined", n.mined());
    }

    private static String dimension(String name) {
        if (!DIMENSIONS.contains(name)) throw new Refused(400, "There is no such dimension.");
        return name;
    }

    /** /tile/terrain/overworld/1/0/0.png, or /tile/ages/... with ?show=1 for new, 2 for old and 4 for 1.12, added up. v is its stamp from /api/tiles. */
    private void tile(HttpExchange exchange, String path) throws IOException {
        String[] parts = path.split("/");
        if (parts.length != 7 || !parts[6].endsWith(".png")) throw new Refused(404, "There is nothing here.");
        String dimension = dimension(parts[3]);
        int level, x, z;
        try {
            level = Integer.parseInt(parts[4]);
            x = Integer.parseInt(parts[5]);
            z = Integer.parseInt(parts[6].substring(0, parts[6].length() - 4));
        } catch (NumberFormatException e) {
            throw new Refused(404, "There is nothing here.");
        }
        if (level < SavedWorldMap.FIRST_LEVEL || level > SavedWorldMap.LAST_LEVEL) throw new Refused(404, "There is nothing here.");
        var query = query(exchange);
        byte[] png;
        // One at a time, so the website never takes more than one core from the flying.
        synchronized (drawing) {
            png = switch (parts[2]) {
                case "terrain" -> map.terrain(dimension, level, x, z);
                case "ages" -> {
                    int show = (int) number(query, "show", 0, 7);
                    yield map.ages(dimension, level, x, z, (show & 1) != 0, (show & 2) != 0, (show & 4) != 0);
                }
                default -> throw new Refused(404, "There is nothing here.");
            };
        }
        // With a stamp the address changes when the tile does.
        exchange.getResponseHeaders().set("Cache-Control", png != null && query.containsKey("v") ? "private, max-age=" + Logins.LASTS / 1000 : "private, no-cache");
        if (png == null) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }
        CRC32 sum = new CRC32();
        sum.update(png);
        String tag = "\"" + Long.toHexString(sum.getValue()) + "-" + png.length + "\"";
        exchange.getResponseHeaders().set("ETag", tag);
        if (tag.equals(exchange.getRequestHeaders().getFirst("If-None-Match"))) exchange.sendResponseHeaders(304, -1);
        else send(exchange, "image/png", png);
    }

    // Answers

    private ObjectNode named() {
        PilotState s = pilot.state();
        return WebSettings.JSON.createObjectNode().put("account", s == null || s.account() == null ? "" : s.account());
    }

    private static ObjectNode said(boolean ok, String text) {
        // Who isn't logged in doesn't get to know whose website this is.
        return WebSettings.JSON.createObjectNode().put("ok", ok).put("text", text);
    }

    private static void json(HttpExchange exchange, int code, JsonNode answer) throws IOException {
        byte[] bytes = answer.toString().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(code, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    static void send(HttpExchange exchange, String type, byte[] bytes) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
    }
}
