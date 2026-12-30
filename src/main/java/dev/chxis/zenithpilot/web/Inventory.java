package dev.chxis.zenithpilot.web;

import com.sun.net.httpserver.HttpExchange;
import dev.chxis.zenithpilot.core.Item;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/**
 * What the account has with it, and the pictures for that. The pictures belong to Mojang, so they aren't in the plugin: the owner makes them from the
 * installed game with "gradlew itemPack" and puts the file in the plugin's folder. Without it the website draws simple shapes.
 */
final class Inventory {
    static final String PATH = "/item-pack/", FILE = "item-pack.zip";
    private static final Logger LOG = LoggerFactory.getLogger("ZenithPilot");
    private static final int MOST_BYTES = 4 << 20;
    private static final Pattern NAME = Pattern.compile("index\\.json|flat\\.png|ui\\.png|b[0-9]{1,4}\\.png");

    private final Path file;
    /** Of the file looked at last, and null for the version if it was no good. */
    private String looked = "", version;

    Inventory(Path folder) { file = folder.resolve(FILE); }

    /** Changes when the file does, and is null without a good one. */
    synchronized String version() {
        String now;
        try {
            now = Long.toHexString(Files.getLastModifiedTime(file).toMillis()) + "-" + Long.toHexString(Files.size(file));
        } catch (NoSuchFileException e) {
            now = "";
        } catch (IOException e) {
            LOG.warn("Can't look at {}: {}", FILE, e.toString());
            return null;
        }
        if (now.equals(looked)) return version;
        looked = now;
        version = null;
        if (!now.isEmpty()) try {
            for (String name : List.of("index.json", "flat.png", "ui.png")) if (read(name) == null) throw new IOException("There is no " + name + " in it");
            version = now;
        } catch (IOException e) {
            LOG.warn("The website can't use {}: {}", FILE, e.toString());
        }
        return version;
    }

    /** Null if there is no such picture. */
    private byte[] read(String name) throws IOException {
        if (!NAME.matcher(name).matches()) return null;
        try (var zip = new ZipFile(file.toFile())) {
            var entry = zip.getEntry(name);
            if (entry == null) return null;
            try (var in = zip.getInputStream(entry)) {
                byte[] bytes = in.readNBytes(MOST_BYTES + 1);
                return bytes.length > MOST_BYTES ? null : bytes;
            }
        }
    }

    /** @param asked the version in the address. @return false if there is no such picture */
    boolean picture(HttpExchange exchange, String name, String asked) throws IOException {
        String version = version();
        byte[] bytes = version == null ? null : read(name);
        if (bytes == null) return false;
        // The address changes when the file does.
        exchange.getResponseHeaders().set("Cache-Control", version.equals(asked) ? "private, immutable, max-age=" + Logins.LASTS / 1000 : "private, no-cache");
        WebSite.send(exchange, name.endsWith(".json") ? "application/json; charset=utf-8" : "image/png", bytes);
        return true;
    }

    ObjectNode list(ObjectNode out, List<Item> items, int held) {
        out.put("pack", version()).put("held", held);
        add(out.putArray("items"), items);
        return out;
    }

    private static void add(ArrayNode to, List<Item> items) {
        for (Item i : items) {
            var one = to.addObject().put("slot", i.slot()).put("name", i.name()).put("count", i.count()).put("left", i.left()).put("most", i.most());
            Item.Look look = i.look();
            if (look.called() != null) one.put("called", look.called());
            if (look.glint()) one.put("glint", true);
            if (look.rarity() > 0) one.put("rarity", look.rarity());
            if (!look.enchantments().isEmpty()) {
                var all = one.putObject("enchantments");
                for (Item.Enchantment e : look.enchantments()) all.put(e.name(), e.level());
            }
            if (look.potion() != null) one.put("potion", look.potion());
            if (look.color() >= 0) one.put("color", look.color());
            if (look.trim() != null) one.put("trim", look.trim());
            if (look.flight() > 0) one.put("flight", look.flight());
            if (!look.inside().isEmpty()) add(one.putArray("inside"), look.inside());
        }
    }
}
