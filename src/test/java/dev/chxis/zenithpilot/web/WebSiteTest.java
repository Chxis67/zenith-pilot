package dev.chxis.zenithpilot.web;

import dev.chxis.zenithpilot.core.Course;
import dev.chxis.zenithpilot.core.Finds;
import dev.chxis.zenithpilot.core.Item;
import dev.chxis.zenithpilot.core.Leads;
import dev.chxis.zenithpilot.core.LikelyTrails;
import dev.chxis.zenithpilot.core.Job;
import dev.chxis.zenithpilot.core.Pilot;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.Tasks;
import dev.chxis.zenithpilot.nether.Land;
import dev.chxis.zenithpilot.nether.LandMemory;
import dev.chxis.zenithpilot.task.Disk;
import dev.chxis.zenithpilot.world.Portals;
import dev.chxis.zenithpilot.world.SavedWorldMap;
import dev.chxis.zenithpilot.world.SavedWorldMapTest;
import dev.chxis.zenithpilot.xaero.SurfaceLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalLong;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebSiteTest {
    @TempDir Path folder;
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<String> asked = new ArrayList<>();
    private SavedWorldMap map;
    private WebSite site;
    private String password;
    private volatile PilotState now;

    @BeforeEach void start() throws IOException {
        Files.writeString(folder.resolve("website.json"), "{\"port\": 0, \"accounts\": [{\"name\": \"Second\", \"address\": \"http://192.168.0.2:8643\"}]}");
        WebSettings settings = WebSettings.load(folder);
        password = Files.readString(folder.resolve(WebSettings.PASSWORD_FILE)).trim();
        PilotState state = new PilotState("Tester", true, true, 30, false, true, false, "minecraft:overworld", 100.123, Double.NaN, 100, 0, 30, 20, 20, 5, 400, 100, 1, "Testing", null);
        List<Finds.Find> finds = List.of(new Finds.Find(5, "overworld", 1, 2, 3, "<b>Stash</b>", "why", true, 65));
        map = new SavedWorldMap(folder.resolve("map"), 100, () -> new PilotState("Tester", true, false, 0, false, true, false, "overworld", 1, 1, 1, 0, 1, 1, 1, 1, 1, 1, 1, "", null), () -> null, () -> finds);
        SavedWorldMapTest.fill(map);
        map.close();
        site = new WebSite(settings, pilot(state), tasks(), () -> finds, map, place -> place * 60L);
        site.start();
    }

    @AfterEach void stop() { site.stop(); }

    private HttpRequest.Builder to(String path) { return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + site.port() + path)); }
    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception { return client.send(request.build(), BodyHandlers.ofString()); }
    private HttpRequest.Builder post(String path, String body) { return to(path).header("X-Zenith-Pilot", "1").POST(BodyPublishers.ofString(body)); }

    private String login() throws Exception {
        var answer = send(post("/api/login", "{\"password\":\"" + password + "\"}"));
        assertEquals(200, answer.statusCode());
        String cookie = answer.headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(cookie.contains("HttpOnly") && cookie.contains("SameSite=Strict"));
        return cookie.substring(0, cookie.indexOf(';'));
    }

    private static JsonNode json(HttpResponse<String> answer) { return WebSettings.JSON.readTree(answer.body()); }

    @Test void nothingWithoutLogin() throws Exception {
        for (String path : List.of("/api/state", "/api/items", "/api/plan", "/api/finds", "/api/leads?dimension=overworld", "/api/route", "/api/tiles", "/api/estimate", "/api/nether?x=1&z=1", "/api/today", "/api/days", "/api/splits", "/api/portals?dimension=overworld&x1=0&z1=0&x2=1&z2=1&apart=0", "/api/trails?dimension=overworld&x1=0&z1=0&x2=1&z2=1&step=1", "/tile/terrain/overworld/1/0/0.png", "/item-pack/index.json", "/item-pack/b1.png?v=1", "/other")) {
            var answer = send(to(path));
            assertEquals(401, answer.statusCode(), path);
            assertFalse(answer.body().contains("Tester"));
        }
        assertEquals(401, send(post("/api/do", "{\"do\":\"pause\"}")).statusCode());
        assertEquals(401, send(to("/api/state").header("Cookie", "zenith_pilot_" + site.port() + "=guess")).statusCode());
        assertTrue(asked.isEmpty());
        var page = send(to("/"));
        assertEquals(200, page.statusCode());
        assertTrue(page.headers().firstValue("Content-Security-Policy").orElse("").contains("frame-ancestors 'none'"));
    }

    @Test void loginAndLogout() throws Exception {
        assertEquals(401, send(post("/api/login", "{\"password\":\"wrong\"}")).statusCode());
        String cookie = login();
        assertFalse(Files.exists(folder.resolve(WebSettings.PASSWORD_FILE)));
        JsonNode state = json(send(to("/api/state").header("Cookie", cookie)));
        assertEquals("Tester", state.path("account").asString());
        assertEquals("overworld", state.path("dimension").asString());
        assertEquals(1800, state.path("queueSeconds").asInt());
        assertEquals(100.12, state.path("x").asDouble());
        assertTrue(state.path("y").isNull());
        assertEquals("Second", state.path("accounts").path(0).path("name").asString());
        assertEquals(200, send(post("/api/logout", "{}").header("Cookie", cookie)).statusCode());
        assertEquals(401, send(to("/api/state").header("Cookie", cookie)).statusCode());
    }

    @Test void guessingStops() throws Exception {
        for (int i = 0; i < Logins.TRIES; i++) assertEquals(401, send(post("/api/login", "{\"password\":\"wrong\"}")).statusCode());
        assertEquals(429, send(post("/api/login", "{\"password\":\"" + password + "\"}")).statusCode());
    }

    @Test void otherSitesCantSend() throws Exception {
        String cookie = login();
        assertEquals(403, send(to("/api/do").header("Cookie", cookie).POST(BodyPublishers.ofString("{\"do\":\"logout\"}"))).statusCode());
        assertEquals(403, send(post("/api/do", "{\"do\":\"logout\"}").header("Cookie", cookie).header("Origin", "http://evil.example")).statusCode());
        assertEquals(403, send(post("/api/do", "{\"do\":\"logout\"}").header("Cookie", cookie).header("Origin", "null")).statusCode());
        assertEquals(403, send(post("/api/do", "{\"do\":\"logout\"}").header("Cookie", cookie).header("Sec-Fetch-Site", "same-site")).statusCode());
        assertTrue(asked.isEmpty());
        assertEquals(200, send(post("/api/do", "{\"do\":\"logout\"}").header("Cookie", cookie).header("Origin", "http://127.0.0.1:" + site.port())).statusCode());
        assertEquals(List.of("logOut"), asked);
    }

    @Test void ordersReachTheTasks() throws Exception {
        String cookie = login();
        for (String body : List.of("{\"do\":\"fly\",\"x\":10,\"z\":-20,\"after\":\"SPIRAL\"}", "{\"do\":\"spiral\",\"gap\":12}", "{\"do\":\"spiral\",\"x\":1,\"z\":2,\"gap\":12}",
                "{\"do\":\"lanes\",\"x\":1,\"z\":2,\"gap\":3,\"length\":600,\"yaw\":-90}", "{\"do\":\"box\",\"x1\":1,\"z1\":2,\"x2\":3,\"z2\":4,\"gap\":5}", "{\"do\":\"height\",\"y\":200}", "{\"do\":\"gap\",\"gap\":0}")) {
            JsonNode answer = json(send(post("/api/do", body).header("Cookie", cookie)));
            assertTrue(answer.path("ok").asBoolean(), body);
            assertEquals("Tester", answer.path("account").asString());
        }
        assertEquals(List.of("fly 10.0 -20.0 SPIRAL", "spiral NaN NaN 12", "spiral 1.0 2.0 12", "lanes 1.0 2.0 3 600 -90.0", "box 1.0 2.0 3.0 4.0 5", "height 200", "gap 0"), asked);
        asked.clear();
        assertTrue(json(send(post("/api/do", "{\"do\":\"trail\",\"x\":8,\"z\":-24,\"yaw\":-45}").header("Cookie", cookie))).path("ok").asBoolean());
        assertEquals(List.of("trail 8.0 -24.0 -45.0"), asked);
        // A place without a direction, or half a place, is a mistake and not "here".
        assertEquals(400, send(post("/api/do", "{\"do\":\"trail\",\"x\":8,\"z\":-24}").header("Cookie", cookie)).statusCode());
        assertEquals(400, send(post("/api/do", "{\"do\":\"trail\",\"x\":8,\"yaw\":1}").header("Cookie", cookie)).statusCode());
        assertFalse(json(send(post("/api/do", "{\"do\":\"trail\"}").header("Cookie", cookie))).path("ok").asBoolean());
    }

    @Test void goesOnWithWhatWasReplaced() throws Exception {
        String cookie = login();
        JsonNode state = json(send(to("/api/state").header("Cookie", cookie))), one = state.path("kept").get(0);
        assertTrue(state.path("keepsThis").asBoolean());
        assertEquals(1, state.path("kept").size());
        assertEquals("{\"at\":1700000000123,\"dimension\":\"overworld\",\"text\":\"Spiral, lane 9\",\"nether\":null,\"x\":10,\"z\":-20.5,\"blocks\":null,\"seconds\":null}".replace("\"x\":10,", "\"x\":10.0,"), one.toString());
        assertTrue(json(send(post("/api/do", "{\"do\":\"continue\",\"at\":1700000000123}").header("Cookie", cookie))).path("ok").asBoolean());
        assertEquals(List.of("go on with 1700000000123"), asked);
        for (String bad : List.of("", ",\"at\":\"1\"", ",\"at\":0", ",\"at\":1e300")) assertEquals(400, send(post("/api/do", "{\"do\":\"continue\"" + bad + "}").header("Cookie", cookie)).statusCode(), bad);
        assertEquals(401, send(post("/api/do", "{\"do\":\"continue\",\"at\":5}")).statusCode());
    }

    @Test void savedSplits() throws Exception {
        String cookie = login();
        JsonNode answer = json(send(to("/api/splits").header("Cookie", cookie)));
        assertEquals(1, answer.path("all").asInt());
        assertEquals("{\"number\":4,\"left\":false,\"dimension\":\"the_end\",\"seen\":5,\"own\":true,\"going\":false,\"x\":1.5,\"z\":-2.0,\"yaw\":90.0,\"blocks\":null,\"seconds\":null}", answer.path("splits").get(0).toString());
        assertTrue(json(send(post("/api/do", "{\"do\":\"split\",\"number\":4}").header("Cookie", cookie))).path("ok").asBoolean());
        assertEquals(List.of("split 4"), asked);
        for (String bad : List.of("", ",\"number\":\"4\"", ",\"number\":0", ",\"number\":1e12")) assertEquals(400, send(post("/api/do", "{\"do\":\"split\"" + bad + "}").header("Cookie", cookie)).statusCode(), bad);
        assertEquals(401, send(post("/api/do", "{\"do\":\"split\",\"number\":4}")).statusCode());
    }

    @Test void whatDiscordHearsAbout() throws Exception {
        String cookie = login();
        assertEquals(40, json(send(to("/api/state").header("Cookie", cookie))).path("discordFrom").asInt());
        assertEquals(65, json(send(to("/api/finds").header("Cookie", cookie))).path("finds").get(0).path("score").asInt());
        assertTrue(json(send(post("/api/do", "{\"do\":\"discord-from\",\"score\":60}").header("Cookie", cookie))).path("ok").asBoolean());
        assertEquals(List.of("discord from 60"), asked);
        for (String bad : List.of("", ",\"score\":\"4\"", ",\"score\":-1", ",\"score\":101")) assertEquals(400, send(post("/api/do", "{\"do\":\"discord-from\"" + bad + "}").header("Cookie", cookie)).statusCode(), bad);
        assertEquals(401, send(post("/api/do", "{\"do\":\"discord-from\",\"score\":60}")).statusCode());
    }

    @Test void roundsAroundFinds() throws Exception {
        String cookie = login();
        JsonNode state = json(send(to("/api/state").header("Cookie", cookie)));
        assertTrue(state.path("circle").asBoolean());
        assertEquals("Flying once around the stash", state.path("round").asString());
        assertFalse(state.path("findsStamp").asString().isEmpty());
        assertTrue(json(send(post("/api/do", "{\"do\":\"circle\",\"on\":false}").header("Cookie", cookie))).path("ok").asBoolean());
        assertEquals(List.of("circle false"), asked);
        assertEquals(400, send(post("/api/do", "{\"do\":\"circle\"}").header("Cookie", cookie)).statusCode());
        assertEquals(401, send(post("/api/do", "{\"do\":\"circle\",\"on\":true}")).statusCode());
    }

    @Test void theDaysBeforeToday() throws Exception {
        String cookie = login();
        assertEquals("[]", json(send(to("/api/days").header("Cookie", cookie))).path("days").toString());
        Files.writeString(folder.resolve("diary-days.json"), "[{\"day\":{\"from\":5000,\"seconds\":70,\"blocks\":1999.6,\"elytras\":1,\"rockets\":8},\"finds\":2},{\"day\":{\"from\":9000,\"seconds\":1,\"blocks\":3},\"finds\":0}]");
        site.count(new dev.chxis.zenithpilot.task.Diary(folder, new dev.chxis.zenithpilot.task.Disk((text, e) -> { }), List::of, java.time.ZoneOffset.UTC, d -> { }));
        assertEquals("[{\"from\":9000,\"blocks\":3,\"finds\":0,\"elytras\":0,\"rockets\":0},{\"from\":5000,\"blocks\":2000,\"finds\":2,\"elytras\":1,\"rockets\":8}]",
            json(send(to("/api/days").header("Cookie", cookie))).path("days").toString());
    }

    @Test void travelMenu() throws Exception {
        String cookie = login();
        for (String body : List.of("{\"do\":\"fly\",\"x\":1,\"z\":2,\"by\":\"nether\",\"after\":\"SPIRAL\",\"gap\":20}", "{\"do\":\"fly\",\"x\":1,\"z\":2,\"by\":\"overworld\",\"after\":\"LANES\",\"gap\":9,\"length\":50,\"yaw\":90}")) {
            assertTrue(json(send(post("/api/do", body).header("Cookie", cookie))).path("ok").asBoolean(), body);
        }
        assertEquals(List.of("nether 1.0 2.0 SPIRAL 20", "fly 1.0 2.0 LANES 9 50 90.0"), asked);
        asked.clear();
        for (String wrong : List.of("\"by\":\"boat\"", "\"by\":\"nether\",\"gap\":-1", "\"gap\":\"9\"", "\"length\":0", "\"yaw\":1000", "\"by\":\"nether\",\"after\":\"FALL\"")) {
            assertEquals(400, send(post("/api/do", "{\"do\":\"fly\",\"x\":1,\"z\":2," + wrong + "}").header("Cookie", cookie)).statusCode(), wrong);
        }
        assertEquals(400, send(to("/api/travel?x=1").header("Cookie", cookie)).statusCode());
        assertEquals(400, send(to("/api/travel?x=1&z=NaN").header("Cookie", cookie)).statusCode());
        assertEquals(401, send(to("/api/travel?x=1&z=2")).statusCode());

        // Automatic: only the way the card said.
        for (String wrong : List.of("", ",\"expect\":\"boat\"")) {
            assertEquals(400, send(post("/api/do", "{\"do\":\"fly\",\"x\":1,\"z\":2,\"by\":\"auto\"" + wrong + "}").header("Cookie", cookie)).statusCode(), wrong);
        }
        assertTrue(asked.isEmpty());
        assertTrue(json(send(post("/api/do", "{\"do\":\"fly\",\"x\":1,\"z\":2,\"by\":\"auto\",\"expect\":\"nether\"}").header("Cookie", cookie))).path("ok").asBoolean());
        assertEquals(List.of("travel 1.0 2.0 CIRCLE true"), asked);
        asked.clear();
        assertTrue(json(send(post("/api/do", "{\"do\":\"nether-from\",\"blocks\":20000}").header("Cookie", cookie))).path("ok").asBoolean());
        assertEquals(List.of("nether from 20000"), asked);
        asked.clear();
        assertEquals(400, send(post("/api/do", "{\"do\":\"nether-from\",\"blocks\":-1}").header("Cookie", cookie)).statusCode());
        assertEquals(15_000, json(send(to("/api/state").header("Cookie", cookie))).path("netherFrom").asInt());

        // The two switches.
        JsonNode was = json(send(to("/api/state").header("Cookie", cookie)));
        assertTrue(was.path("swap").asBoolean() && was.path("airplace").asBoolean());
        assertEquals("saves false", json(send(post("/api/do", "{\"do\":\"swap\",\"on\":false}").header("Cookie", cookie))).path("text").asString());
        assertFalse(json(send(to("/api/state").header("Cookie", cookie))).path("swap").asBoolean());
        assertFalse(json(send(post("/api/do", "{\"do\":\"airplace\",\"on\":false}").header("Cookie", cookie))).path("ok").asBoolean());
        for (String wrong : List.of("{\"do\":\"swap\"}", "{\"do\":\"swap\",\"on\":\"no\"}", "{\"do\":\"airplace\",\"on\":0}"))
            assertEquals(400, send(post("/api/do", wrong).header("Cookie", cookie)).statusCode());

        // The bad moments.
        assertEquals(2, was.path("badMoments").asInt());
        assertEquals("Logged out: a player was 41 blocks away. At that time: Climbing, at Y 204.", was.path("lastBad").path("text").asString());
        assertTrue(was.path("moments").asBoolean());
        assertEquals("records false", json(send(post("/api/do", "{\"do\":\"moments\",\"on\":false}").header("Cookie", cookie))).path("text").asString());
        assertFalse(json(send(to("/api/state").header("Cookie", cookie))).path("moments").asBoolean());

        // Ending a running trip, and the place it was sent to.
        assertFalse(json(send(post("/api/do", "{\"do\":\"stop-trip\"}").header("Cookie", cookie))).path("ok").asBoolean());
        assertEquals(403, send(to("/api/do").POST(BodyPublishers.ofString("{\"do\":\"stop-trip\"}")).header("Cookie", cookie)).statusCode());
        JsonNode state = json(send(to("/api/state").header("Cookie", cookie)));
        assertTrue(state.path("trip").isNull() && !state.path("tripInNether").asBoolean());
        assertEquals("overworld", state.path("goal").path("dimension").asString());
        assertEquals(-800, state.path("goal").path("z").asInt());
        assertTrue(state.path("goal").path("seconds").isNull(), "NaN isn't known");
        assertEquals("the_end", json(send(to("/api/plan").header("Cookie", cookie))).path("dimension").asString(), "of the plan, not where it is");

        // What it works on: numbers with the state, and the shape with the plan.
        JsonNode job = state.path("job");
        assertEquals("BOX", job.path("kind").asString());
        assertEquals("the_end", job.path("dimension").asString());
        assertEquals(99.9, job.path("percent").asDouble(), "not 100 before the end");
        assertEquals(8, job.path("lanes").asInt());
        assertEquals(6.5, job.path("back").path("z").asDouble());
        assertTrue(job.path("seconds").isNull() && job.path("out").isNull());
        JsonNode times = job.path("times");
        assertEquals(120, times.path("lane").asInt());
        assertTrue(!times.path("on").asBoolean() && times.path("line").isNull(), "it isn't in the End, so nothing is left of a lane");
        assertTrue(times.path("round").isNull());
        assertTrue(state.path("loggedOut").asBoolean());
        assertEquals(1234, state.path("backAt").asInt());
        JsonNode shape = json(send(to("/api/plan").header("Cookie", cookie))).path("job");
        assertEquals(8, shape.path("outline").size());
        assertEquals(400, shape.path("searched").path(0).path(5).asInt());
        assertEquals(401, send(to("/api/plan")).statusCode());

        // In the queue nobody knows where it is.
        JsonNode t = json(send(to("/api/travel?x=36100&z=100").header("Cookie", cookie)));
        assertFalse(t.path("overworld").path("known").asBoolean() || t.path("nether").path("known").asBoolean());
        assertEquals("This can't fly in the nether.", t.path("nether").path("refused").asString());
        now = new PilotState("Tester", true, false, 0, false, true, false, "minecraft:overworld", 100, 500, 100, 0, 30, 20, 20, 5, 400, 100, 1, "Testing", null);
        t = json(send(to("/api/travel?x=36100&z=100").header("Cookie", cookie)));
        assertEquals("nether", t.path("auto").path("by").asString());
        assertEquals("because", t.path("auto").path("why").asString());
        JsonNode over = t.path("overworld"), nether = t.path("nether");
        assertEquals(36_000, over.path("blocks").asInt());
        assertEquals(1200, over.path("seconds").asInt());
        assertFalse(over.path("enough").asBoolean(), "no chestplate, so 360 durability for 58");
        assertEquals("Elytra durability", over.path("needs").path(1).path("name").asString());
        assertTrue(nether.path("known").asBoolean());
        assertEquals(328, nether.path("seconds").asInt());
        assertTrue(nether.path("text").asString().startsWith("Usually about 5 min"), nether.toString());
        assertTrue(nether.path("needs").size() > 8);
        assertTrue(asked.isEmpty(), "it only counts");
        JsonNode box = json(send(to("/api/estimate?x1=0&z1=0&x2=900&z2=900&gap=9").header("Cookie", cookie)));
        assertEquals(77, box.path("seconds").asInt());
        assertEquals(2, box.path("needs").size());
    }

    @Test void itemsAreOnlyForLooking() throws Exception {
        String cookie = login();
        var items = json(send(to("/api/items").header("Cookie", cookie))).path("items");
        assertEquals(2, items.size());
        assertEquals("elytra", items.get(0).path("name").asString());
        assertEquals(253, items.get(0).path("left").asInt());
        assertEquals(64, items.get(1).path("count").asInt());
        assertEquals(404, send(post("/api/items", "{\"slot\":9}").header("Cookie", cookie)).statusCode());
        assertTrue(asked.isEmpty());
    }

    @Test void whereToSearch() throws Exception {
        String cookie = login();
        // Before the plugin has any.
        assertEquals(404, send(to("/api/leads?dimension=overworld").header("Cookie", cookie)).statusCode());
        assertEquals(404, send(post("/api/do", "{\"do\":\"hide\",\"id\":\"a\"}").header("Cookie", cookie)).statusCode());
        site.suggest(new Leads() {
            @Override public List<Lead> best(String dimension, double x, double z, int most) {
                asked.add("best " + dimension + " " + x);
                return List.of(new Lead("a", Kind.TRAIL, dimension, 10, -20, 45, true, 12.345, "Why <b>"), new Lead("b", Kind.PATCH, dimension, 1, 2, Float.NaN, false, Double.NaN, "Wide"));
            }
            @Override public boolean ready() { return true; }
            @Override public Tasks.Answer hide(String id) {
                asked.add("hide " + id);
                return new Tasks.Answer(true, "Hidden.");
            }
            @Override public Tasks.Answer showHidden() {
                asked.add("show");
                return new Tasks.Answer(true, "Shown.");
            }
            @Override public int hidden() { return 3; }
        });
        JsonNode all = json(send(to("/api/leads?dimension=overworld").header("Cookie", cookie)));
        assertEquals(3, all.path("hidden").asInt());
        assertTrue(all.path("ready").asBoolean());
        JsonNode first = all.path("leads").path(0), second = all.path("leads").path(1);
        assertEquals("Trail goes on here", first.path("title").asString());
        assertEquals(45, first.path("yaw").asDouble());
        assertTrue(first.path("good").asBoolean());
        assertTrue(second.path("yaw").isNull() && second.path("away").isNull());
        assertEquals(200, send(to("/api/leads?dimension=the_nether").header("Cookie", cookie)).statusCode());
        assertTrue(json(send(post("/api/do", "{\"do\":\"hide\",\"id\":\"a\"}").header("Cookie", cookie))).path("ok").asBoolean());
        assertTrue(json(send(post("/api/do", "{\"do\":\"show-hidden\"}").header("Cookie", cookie))).path("ok").asBoolean());
        // It is still in the queue, so there is no distance.
        assertEquals(List.of("best overworld NaN", "best the_nether NaN", "hide a", "show"), asked);
    }

    @Test void likelyTrails() throws Exception {
        String cookie = login(), at = "/api/likely?dimension=overworld&x1=-10&z1=-20&x2=30&z2=40&shortest=5";
        assertEquals(404, send(to(at).header("Cookie", cookie)).statusCode());
        site.foresee(new LikelyTrails() {
            @Override public List<Piece> in(String dimension, double west, double north, double east, double south, double shortest, int most) {
                asked.add(dimension + " " + west + " " + north + " " + east + " " + south + " " + shortest);
                return List.of(new Piece(1, 2, 3, 4, Kind.LIKELY), new Piece(5, 6, 7, 8, Kind.GOES_ON));
            }
            @Override public boolean ready() { return false; }
        });
        JsonNode all = json(send(to(at).header("Cookie", cookie)));
        assertFalse(all.path("ready").asBoolean());
        assertEquals("[[1,2,3,4,\"LIKELY\"],[5,6,7,8,\"GOES_ON\"]]", all.path("trails").toString());
        assertEquals(List.of("overworld -10.0 -20.0 30.0 40.0 5.0"), asked);
        assertEquals(400, send(to("/api/likely?dimension=overworld&x1=a").header("Cookie", cookie)).statusCode());
        assertEquals(401, send(to(at)).statusCode());
    }

    @Test void netherPortals() throws Exception {
        String cookie = login(), box = "&x1=-100&z1=-100&x2=100&z2=100", at = "/api/portals?dimension=the_nether" + box + "&apart=16";
        assertEquals(404, send(to(at).header("Cookie", cookie)).statusCode());
        Files.writeString(folder.resolve("portals.txt"), "n -3 2 1760000000\nn 400 2 1760000000\no 1 1 1750000000\n");
        site.show(new Portals(folder, new Disk((text, e) -> { }), text -> { }));
        JsonNode nether = json(send(to(at).header("Cookie", cookie)));
        assertEquals("the_nether", nether.path("dimension").asString());
        assertEquals("[-3,2,1760000000]", nether.path("portals").toString());
        assertEquals("[1,1,1750000000]", json(send(to(at.replace("the_nether", "overworld")).header("Cookie", cookie))).path("portals").toString());
        for (String bad : List.of("/api/portals", at.replace("the_nether", "../x"), at.replace("apart=16", "apart=NaN"), at.replace("x1=-100", "x1=a"))) {
            assertEquals(400, send(to(bad).header("Cookie", cookie)).statusCode(), bad);
        }
        assertEquals(401, send(to(at)).statusCode());
    }

    @Test void allTrails() throws Exception {
        String cookie = login(), at = "/api/trails?dimension=overworld&x1=-100&z1=-100&x2=100&z2=100&step=1";
        JsonNode none = json(send(to(at).header("Cookie", cookie)));
        assertEquals("overworld", none.path("dimension").asString());
        assertEquals("[][]", none.path("lines").toString() + none.path("marks"));
        for (String bad : List.of("/api/trails", at.replace("overworld", "../x"), at.replace("step=1", "step=NaN"), at.replace("x1=-100", "x1=a"))) {
            assertEquals(400, send(to(bad).header("Cookie", cookie)).statusCode(), bad);
        }
    }

    @Test void rememberedNetherLand() throws Exception {
        String cookie = login(), at = "/api/remembered?x1=-100&z1=-100&x2=100&z2=100&apart=0";
        assertEquals(404, send(to(at).header("Cookie", cookie)).statusCode());
        var memory = new LandMemory(folder.resolve("nether-land"), 1, () -> 0);
        var land = new Land();
        land.memory(memory);
        long[] none = new long[Land.LONGS];
        for (int x = -2; x < 2; x++) land.came(x, 1, new Land.Blocks(none, none, none, none));
        memory.close();
        site.show(memory);
        JsonNode found = json(send(to(at).header("Cookie", cookie)));
        assertEquals(1, found.path("chunks").asInt());
        assertEquals(6, found.path("rows").size());
        assertEquals(400, send(to(at.replace("x1=-100", "x1=a")).header("Cookie", cookie)).statusCode());
        assertEquals(401, send(to(at)).statusCode());
    }

    @Test void itemPicturesNeedALoginAndARealName() throws Exception {
        String cookie = login();
        assertEquals(404, send(to("/item-pack/index.json").header("Cookie", cookie)).statusCode());
        InventoryTest.pack(folder, "index.json", "flat.png", "ui.png", "b7.png", "secret.txt");
        assertEquals(401, send(to("/item-pack/index.json")).statusCode());
        String version = json(send(to("/api/items").header("Cookie", cookie))).path("pack").asString();
        var picture = send(to("/item-pack/b7.png?v=" + version).header("Cookie", cookie));
        assertEquals("b7.png", picture.body());
        assertEquals("image/png", picture.headers().firstValue("Content-Type").orElse(""));
        assertTrue(picture.headers().firstValue("Cache-Control").orElse("").startsWith("private, immutable"));
        assertEquals("private, no-cache", send(to("/item-pack/b7.png?v=old").header("Cookie", cookie)).headers().firstValue("Cache-Control").orElse(""));
        for (String name : List.of("", "b8.png", "secret.txt", "../website.json", "%2e%2e/website.json", "..%2fwebsite.json", "b7.png/", "B7.png", "b7.png%00", "b-1.png", "item-pack.zip")) {
            assertEquals(404, send(to("/item-pack/" + name).header("Cookie", cookie)).statusCode(), name);
        }
        assertEquals(404, send(post("/item-pack/b7.png", "{}").header("Cookie", cookie)).statusCode());
    }

    @Test void badInputIsRefused() throws Exception {
        String cookie = login();
        for (String body : List.of("", "[]", "{", "{\"do\":\"nothing\"}", "{\"do\":\"fly\",\"x\":10}", "{\"do\":\"fly\",\"x\":1e99,\"z\":0}", "{\"do\":\"fly\",\"x\":\"NaN\",\"z\":0}",
                "{\"do\":\"spiral\",\"x\":5,\"gap\":12}", "{\"do\":\"gap\",\"gap\":-1}", "{\"do\":\"fly\",\"x\":1,\"z\":1,\"after\":\"FALL\"}")) {
            assertEquals(400, send(post("/api/do", body).header("Cookie", cookie)).statusCode(), body);
        }
        assertEquals(413, send(post("/api/do", "{\"do\":\"" + "a".repeat(5000) + "\"}").header("Cookie", cookie)).statusCode());
        assertEquals(405, send(to("/api/state").header("Cookie", cookie).DELETE()).statusCode());
        assertTrue(asked.isEmpty());
        for (String path : List.of("/../website.json", "/%2e%2e/website.json", "/website.json", "/tile/terrain/../1/0/0.png", "/tile/terrain/overworld/99/0/0.png",
                "/tile/terrain/overworld/1/0/x.png", "/tile/secret/overworld/1/0/0.png", "/api/route?dimension=..%2F..", "/api/leads", "/api/leads?dimension=..", "/api/tiles?dimension=..&level=1&x1=0&z1=0&x2=1&z2=1", "/api/tiles?dimension=overworld&level=1&x1=0&z1=0&x2=999&z2=999", "/api/estimate?x1=1")) {
            int code = send(to(path).header("Cookie", cookie)).statusCode();
            assertTrue(code == 404 || code == 400, path + " gave " + code);
        }
    }

    @Test void mapComesAsTiles() throws Exception {
        String cookie = login();
        var tile = send(to("/tile/terrain/overworld/1/0/0.png").header("Cookie", cookie));
        assertEquals(200, tile.statusCode());
        assertEquals("image/png", tile.headers().firstValue("Content-Type").orElse(""));
        String tag = tile.headers().firstValue("ETag").orElseThrow();
        assertEquals(304, send(to("/tile/terrain/overworld/1/0/0.png").header("Cookie", cookie).header("If-None-Match", tag)).statusCode());
        assertEquals(200, send(to("/tile/ages/overworld/1/0/0.png?show=6").header("Cookie", cookie)).statusCode());
        JsonNode list = json(send(to("/api/tiles?dimension=overworld&level=1&x1=-3&z1=-3&x2=3&z2=3").header("Cookie", cookie))).path("tiles");
        String stamp = null;
        for (int i = 0; i < list.size(); i += 3) if (list.path(i).asInt() == 0 && list.path(i + 1).asInt() == 0) stamp = list.path(i + 2).asString();
        assertNotNull(stamp);
        // Only with a stamp may a browser keep it without asking.
        assertTrue(tile.headers().firstValue("Cache-Control").orElse("").contains("no-cache"));
        assertTrue(send(to("/tile/terrain/overworld/1/0/0.png?v=" + stamp).header("Cookie", cookie)).headers().firstValue("Cache-Control").orElse("").startsWith("private, max-age="));
        assertEquals(0, json(send(to("/api/tiles?dimension=overworld&level=1&x1=50&z1=50&x2=51&z2=51").header("Cookie", cookie))).path("tiles").size());
        assertEquals(204, send(to("/tile/terrain/overworld/1/50/50.png").header("Cookie", cookie)).statusCode());
        assertEquals(1, json(send(to("/api/finds").header("Cookie", cookie))).path("finds").size());
        assertEquals(4, json(send(to("/api/plan").header("Cookie", cookie))).path("line").size());
        assertFalse(json(send(to("/api/today").header("Cookie", cookie))).path("known").asBoolean());
        assertEquals(77, json(send(to("/api/estimate?x1=0&z1=0&x2=9&z2=9&gap=5").header("Cookie", cookie))).path("seconds").asInt());
        assertEquals(200, send(to("/api/route?dimension=overworld&x1=0&z1=0&x2=9&z2=9&step=4").header("Cookie", cookie)).statusCode());
    }

    /** One piece as Pack frames it. */
    private static byte[] piece(int bytes, int filledWith) {
        byte[] body = new byte[bytes];
        Arrays.fill(body, (byte) filledWith);
        CRC32 sum = new CRC32();
        sum.update(body);
        return ByteBuffer.allocate(12 + bytes).putInt(0x5a505831).putInt(bytes).putInt((int) sum.getValue()).put(body).array();
    }

    @Test void mapLinkGetsChunksWithItsOwnToken() throws Exception {
        String path = "/xaero/new?since=";
        assertEquals(401, send(to(path).header("Authorization", "Bearer ")).statusCode());

        byte[] small = piece(70_000, 1), big = piece(1_900_000, 2), last = piece(300_000, 3);
        Path chunks = Files.createDirectories(folder.resolve("xaero"));
        Files.write(chunks.resolve("000000000000000.log"), ByteBuffer.allocate(small.length + big.length + last.length).put(small).put(big).put(last).array());
        SurfaceLog log = new SurfaceLog(chunks, 100, null);
        site.open(new MapLinkDoor(folder, log));
        String token = Files.readString(folder.resolve(MapLinkDoor.TOKEN_FILE)).trim();
        assertEquals(64, token.length());

        // Neither opens what the other one is for.
        String cookie = login();
        assertEquals(401, send(to(path).header("Cookie", cookie)).statusCode());
        for (String wrong : List.of("Bearer " + token.substring(1), "Bearer " + token + "0", "Bearer", token, "Basic " + token)) {
            assertEquals(401, send(to(path).header("Authorization", wrong)).statusCode());
        }
        for (String other : List.of("/api/state", "/api/items", "/api/plan", "/api/finds", "/tile/terrain/overworld/1/0/0.png", "/xaero/", "/xaero/new/")) {
            assertEquals(401, send(to(other).header("Authorization", "Bearer " + token)).statusCode(), other);
        }
        assertEquals(401, send(post("/api/do", "{\"do\":\"pause\"}").header("Authorization", "Bearer " + token)).statusCode());
        assertEquals(401, send(post(path, "").header("Authorization", "Bearer " + token)).statusCode());
        assertEquals(405, send(to(path).header("Authorization", "Bearer " + token).DELETE()).statusCode());
        assertTrue(asked.isEmpty());

        var got = new ByteArrayOutputStream();
        String point = "";
        List<Integer> parts = new ArrayList<>();
        while (true) {
            var answer = client.send(to(path + point).header("Authorization", "Bearer " + token).build(), BodyHandlers.ofByteArray());
            point = answer.headers().firstValue("X-Next").orElseThrow();
            if (answer.statusCode() == 204) break;
            assertEquals(200, answer.statusCode());
            parts.add(answer.body().length);
            got.write(answer.body());
        }
        assertEquals(List.of(small.length + big.length, last.length), parts);
        assertArrayEquals(Files.readAllBytes(chunks.resolve("000000000000000.log")), got.toByteArray());

        // It stays the same, so nothing has to be set up again after a restart.
        new MapLinkDoor(folder, log);
        assertEquals(token, Files.readString(folder.resolve(MapLinkDoor.TOKEN_FILE)).trim());
        Files.writeString(folder.resolve(MapLinkDoor.TOKEN_FILE), "short");
        assertThrows(IOException.class, () -> new MapLinkDoor(folder, log));
        log.close();
    }

    @Test void settings() throws IOException {
        String text = Files.readString(folder.resolve("website.json"));
        assertFalse(text.contains(password));
        assertTrue(text.contains("pbkdf2$"));
        // The same password still works after a restart.
        assertTrue(Passwords.matches(password, WebSettings.load(folder).passwordHash));
        Files.writeString(folder.resolve("website.json"), text.replace("\"newPassword\" : \"\"", "\"newPassword\" : \"my own password\""));
        assertTrue(Passwords.matches("my own password", WebSettings.load(folder).passwordHash));
        assertFalse(Files.readString(folder.resolve("website.json")).contains("my own password"));
        assertFalse(Files.exists(folder.resolve(WebSettings.PASSWORD_FILE)));
        Files.writeString(folder.resolve("website.json"), "{\"newPassword\": \"secret words here\", oops}");
        assertFalse(assertThrows(IOException.class, () -> WebSettings.load(folder)).toString().contains("secret"));
        Files.writeString(folder.resolve("website.json"), "{\"accounts\": [{\"name\": \"a\", \"address\": \"javascript:alert(1)\"}]}");
        assertThrows(IOException.class, () -> WebSettings.load(folder));
    }

    private Pilot pilot(PilotState state) {
        now = state;
        return new Pilot() {
            @Override public void follow(Course course) { }
            @Override public Course course() { return null; }
            @Override public void pause(boolean paused) { }
            @Override public boolean paused() { return false; }
            @Override public void flyAbove(int y) { }
            @Override public List<Item> items() { return List.of(new Item(9, "elytra", 1, 253, 432), new Item(36, "firework_rocket", 64, 0, 0)); }
            @Override public PilotState state() { return now; }
            @Override public boolean savesElytra() { return saves; }
            @Override public Tasks.Answer saveElytra(boolean on) { return new Tasks.Answer(true, "saves " + (saves = on)); }
            @Override public Tasks.Answer airPortals(boolean on) { return new Tasks.Answer(false, "It is on a trip."); }
            private volatile boolean records = true;
            @Override public List<dev.chxis.zenithpilot.core.Moment> moments() {
                return List.of(new dev.chxis.zenithpilot.core.Moment(1_800_000_000_000L, dev.chxis.zenithpilot.core.Moment.Kind.LOGGED_OUT, "Logged out: a player was 41 blocks away", "Climbing, at Y 204", "b.gz"),
                    new dev.chxis.zenithpilot.core.Moment(1_799_990_000_000L, dev.chxis.zenithpilot.core.Moment.Kind.DISCONNECTED, "Lost the connection: <b>Timed_out</b>", "", "a.gz"));
            }
            @Override public boolean recordsMoments() { return records; }
            @Override public Tasks.Answer recordMoments(boolean on) { return new Tasks.Answer(true, "records " + (records = on)); }
        };
    }
    private volatile boolean saves = true;

    private Tasks tasks() {
        return new Tasks() {
            private Answer ok(String what) {
                asked.add(what);
                return new Answer(true, what);
            }
            @Override public Answer flyTo(double x, double z, There t) { return ok("fly " + x + " " + z + " " + t.after() + (t.gap() + t.length() == 0 ? "" : " " + t.gap() + " " + t.length() + " " + t.yaw())); }
            @Override public Answer goThroughNether(double x, double z, There t) { return ok("nether " + x + " " + z + " " + t.after() + " " + t.gap()); }
            @Override public dev.chxis.zenithpilot.core.Choice choose(double x, double z) { return new dev.chxis.zenithpilot.core.Choice(true, "because"); }
            @Override public Answer travel(double x, double z, There t, boolean nether) { return ok("travel " + x + " " + z + " " + t.after() + " " + nether); }
            @Override public Goal goal() { return new Goal("minecraft:overworld", 80_000, -800, 1234, Double.NaN, false); }
            @Override public String planDimension() { return "minecraft:the_end"; }
            @Override public Job job() {
                return new Job(Job.Kind.BOX, false, new double[]{5, 6.5}, new Job.Lines(13, 3, 2, 3000, 0, 0, 0, false, new Job.Times(60, false, 120, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, 6000, 9000, 80_000), new Job.Box(3200, 1600, 8, 0.99996, Double.POSITIVE_INFINITY)), null,
                    new Job.Shape(new double[]{0, 0, 3200, 0, 3200, 1600, 0, 1600}, List.of(new double[]{0, 0, 3200, 0, 3200, 400, 0, 400}), List.of(), new double[0]));
            }
            @Override public List<Kept> kept() { return List.of(new Kept(1_700_000_000_123L, "minecraft:overworld", "Spiral, lane 9", 10, -20.5, Double.NaN, Double.NaN, null)); }
            @Override public boolean keepsThis() { return true; }
            @Override public Answer goOnWith(long at) { return ok("go on with " + at); }
            @Override public List<Split> splits() { return List.of(new Split(4, false, "minecraft:the_end", 1.5, -2, 90, 5, Double.NaN, Double.NaN, true, false)); }
            @Override public Answer followSplit(int number) { return ok("split " + number); }
            @Override public Answer circleFinds(boolean on) { return ok("circle " + on); }
            @Override public boolean circlesFinds() { return true; }
            @Override public int discordFrom() { return 40; }
            @Override public Answer discordFrom(int score) { return ok("discord from " + score); }
            @Override public String round() { return "Flying once around the stash"; }
            @Override public boolean isLoggedOut() { return true; }
            @Override public long backAt() { return 1234; }
            @Override public Answer netherFrom(int blocks) { return ok("nether from " + blocks); }
            @Override public Answer spiral(double x, double z, int gap) { return ok("spiral " + x + " " + z + " " + gap); }
            @Override public Answer lanes(double x, double z, int gap, int length, float yaw) { return ok("lanes " + x + " " + z + " " + gap + " " + length + " " + yaw); }
            @Override public Answer box(double x1, double z1, double x2, double z2, int gap) { return ok("box " + x1 + " " + z1 + " " + x2 + " " + z2 + " " + gap); }
            @Override public Answer trail() { return new Answer(false, "No trail here."); }
            @Override public Answer trail(double x, double z, float yaw) { return ok("trail " + x + " " + z + " " + yaw); }
            @Override public Answer zigzags(boolean leave) { return new Answer(false, "No trail here."); }
            @Override public Answer gap(int chunks) { return ok("gap " + chunks); }
            @Override public Answer height(int y) { return ok("height " + y); }
            @Override public Answer strangers(int blocks) { return ok("strangers " + blocks); }
            @Override public Answer pause() { return ok("pause"); }
            @Override public Answer resume() { return ok("resume"); }
            @Override public Answer logOut() { return ok("logOut"); }
            @Override public Answer start() { return ok("start"); }
            @Override public OptionalLong estimate(double x1, double z1, double x2, double z2, int gap) { return OptionalLong.of(77); }
            @Override public double[] plan(int points) { return new double[]{0, 0, 100, 100}; }
        };
    }
}
