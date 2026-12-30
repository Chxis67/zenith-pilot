package dev.chxis.zenithpilot.items;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Makes the pictures for the website's inventory out of an installed game. They belong to Mojang, so the pack stays out of git and out of the plugin.
 * Arguments: the game's jar, the file to write, and optionally how many pixels wide a block's picture is.
 */
public final class ItemPackMaker {
    private static final int FLAT = 16, ACROSS = 32, DOLL = 4;
    private static final String[] UI = {"window=gui/container/inventory", "over=gui/sprites/container/slot_highlight_front", "under=gui/sprites/container/slot_highlight_back",
        "held=gui/sprites/hud/hotbar_selection", "tip=gui/sprites/tooltip/background", "frame=gui/sprites/tooltip/frame", "helmet=gui/sprites/container/slot/helmet",
        "chestplate=gui/sprites/container/slot/chestplate", "leggings=gui/sprites/container/slot/leggings", "boots=gui/sprites/container/slot/boots", "shield=gui/sprites/container/slot/shield"};

    private final Game game;
    private final int size;
    private final List<BufferedImage> flats = new ArrayList<>(), blocks = new ArrayList<>();
    private final Map<Integer, List<Integer>> alike = new HashMap<>();

    private ItemPackMaker(Game game, int size) {
        this.game = game;
        this.size = size;
    }

    static int tinted(int p, int color) {
        return p & 0xff000000 | (p >> 16 & 255) * (color >> 16 & 255) / 255 << 16 | (p >> 8 & 255) * (color >> 8 & 255) / 255 << 8 | (p & 255) * (color & 255) / 255;
    }

    public static void main(String[] args) throws IOException {
        Path to = Path.of(args[1]).toAbsolutePath();
        try (Game game = new Game(new File(args[0]))) {
            new ItemPackMaker(game, args.length > 2 ? Integer.parseInt(args[2]) : 96).make(to);
        }
    }

    private void make(Path to) throws IOException {
        ObjectNode index = Game.JSON.createObjectNode().put("across", ACROSS).put("dollScale", DOLL);
        ObjectNode items = index.putObject("items");
        var missing = new ArrayList<String>();
        for (String name : game.items()) {
            JsonNode model = game.json("assets/minecraft/items/" + name + ".json").path("model");
            ArrayNode usual = layers(model, "");
            if (usual.isEmpty()) {
                missing.add(name);
                continue;
            }
            ObjectNode others = Game.JSON.createObjectNode();
            if (model.path("property").asString("").equals("minecraft:broken")) others.set("broken", layers(model.path("on_true"), ""));
            if (model.path("property").asString("").equals("minecraft:trim_material")) for (JsonNode c : model.path("cases")) others.set(Game.plain(c.path("when").asString()), layers(c.path("model"), ""));
            if (others.isEmpty()) items.set(name, usual);
            else items.set(name, others.set("", usual));
        }
        words(index, items);

        var shelf = new Shelf();
        ObjectNode ui = index.putObject("ui");
        for (String one : UI) {
            String[] parts = one.split("=");
            BufferedImage image = game.picture(parts[1]);
            ui.set(parts[0], shelf.add(parts[0].equals("window") ? image.getSubimage(0, 0, 176, 166) : image));
        }
        ui.set("glint", shelf.add(glint(game.picture("misc/enchanted_glint_item"))));
        letters(index.putArray("font"), shelf);
        ObjectNode doll = index.putObject("doll");
        for (var piece : new Doll(game, DOLL).pictures().entrySet()) {
            int[] edge = edge(piece.getValue());
            if (edge == null) continue;
            doll.set(piece.getKey(), shelf.add(piece.getValue().getSubimage(edge[0], edge[1], edge[2], edge[3])).add(edge[0]).add(edge[1]));
        }

        Files.createDirectories(to.getParent());
        Path half = to.resolveSibling(to.getFileName() + ".part");
        try (var zip = new ZipOutputStream(Files.newOutputStream(half))) {
            put(zip, "index.json", index.toString().getBytes(StandardCharsets.UTF_8));
            put(zip, "flat.png", png(sheet()));
            // One by one, because an inventory only has a few of them.
            for (int i = 0; i < blocks.size(); i++) put(zip, "b" + i + ".png", png(blocks.get(i)));
            put(zip, "ui.png", png(shelf.image()));
        }
        Files.move(half, to, StandardCopyOption.REPLACE_EXISTING);
        System.out.println(items.size() + " items, " + flats.size() + " flat pictures, " + blocks.size() + " drawn blocks, " + Files.size(to) / 1024 + " kB. Without a picture: " + missing);
    }

    // Items

    /** What it looks like in a slot. A layer is a number, or a number, what colors it and the usual color. Blocks have numbers below 0. */
    private ArrayNode layers(JsonNode node, String name) throws IOException {
        ArrayNode out = Game.JSON.createArrayNode();
        switch (Game.plain(node.path("type").asString(""))) {
            case "model" -> model(node, out);
            case "special" -> {
                Model base = Model.read(game, node.path("base").asString());
                Scene scene = Scene.slot(base.side);
                if (new Shapes(scene, game).add(base.turn(), node.path("model"))) block(scene.draw(size, size), out);
            }
            case "composite" -> { for (JsonNode one : node.path("models")) out.addAll(layers(one, name)); }
            case "condition" -> out.addAll(layers(node.path("on_false"), name));
            case "select" -> {
                JsonNode chosen = node.path("fallback");
                if (node.path("property").asString().equals("minecraft:display_context")) for (JsonNode c : node.path("cases")) {
                    if (c.path("when").toString().contains("\"gui\"")) chosen = c.path("model");
                }
                if (chosen.isMissingNode()) chosen = node.path("cases").path(0).path("model");
                out.addAll(layers(chosen, name));
            }
            case "range_dispatch" -> out.addAll(layers(node.path("entries").path(0).path("model"), name));
            default -> { }
        }
        return out;
    }

    private void model(JsonNode node, ArrayNode out) throws IOException {
        Model m = Model.read(game, node.path("model").asString());
        JsonNode tints = node.path("tints");
        if (!m.flat) {
            if (m.elements == null) return;
            Scene scene = Scene.slot(m.side);
            m.addTo(scene, game, i -> tints.has(i) ? color(tints.get(i)) : -1);
            block(scene.draw(size, size), out);
            return;
        }
        for (int i = 0; m.textures.containsKey("layer" + i); i++) {
            BufferedImage picture = game.still(m.texture("#layer" + i));
            if (m.down() != 0 && !m.textures.containsKey("layer1")) picture = lowered(picture, m.down());
            int number = flat(picture);
            JsonNode tint = tints.path(i);
            int color = tint.isObject() ? color(tint) & 0xffffff : 0xffffff;
            String kind = Game.plain(tint.path("type").asString("constant"));
            if (kind.equals("constant") || kind.equals("grass")) kind = "";
            if (kind.isEmpty() && color == 0xffffff) out.add(number);
            else out.addArray().add(number).add(kind).add(color);
        }
    }

    private int color(JsonNode tint) {
        if (Game.plain(tint.path("type").asString()).equals("grass")) try {
            double warm = tint.path("temperature").asDouble(), wet = tint.path("downfall").asDouble() * warm;
            return game.picture("colormap/grass").getRGB((int) ((1 - warm) * 255), (int) ((1 - wet) * 255));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return tint.path("value").asInt(tint.path("default").asInt(-1));
    }

    private static BufferedImage lowered(BufferedImage picture, int by) {
        var out = new BufferedImage(picture.getWidth(), picture.getHeight(), BufferedImage.TYPE_INT_ARGB);
        var g = out.createGraphics();
        g.drawImage(picture, 0, by, null);
        g.dispose();
        return out;
    }

    private int flat(BufferedImage picture) throws IOException {
        if (picture.getWidth() != FLAT || picture.getHeight() != FLAT) throw new IOException("A flat picture of " + picture.getWidth() + " by " + picture.getHeight());
        return number(flats, picture, 0);
    }

    private void block(BufferedImage picture, ArrayNode out) { out.add(-1 - number(blocks, picture, 1)); }

    /** The same picture only goes in once. */
    private int number(List<BufferedImage> all, BufferedImage picture, int kind) {
        int[] pixels = pixels(picture);
        var same = alike.computeIfAbsent(Arrays.hashCode(pixels) * 2 + kind, k -> new ArrayList<>());
        for (int i : same) if (Arrays.equals(pixels(all.get(i)), pixels)) return i;
        all.add(picture);
        same.add(all.size() - 1);
        return all.size() - 1;
    }

    private static int[] pixels(BufferedImage i) { return i.getRGB(0, 0, i.getWidth(), i.getHeight(), null, 0, i.getWidth()); }

    /** Names that aren't just the item's own word with big letters, and the game's order for enchantments. */
    private void words(ObjectNode index, ObjectNode items) throws IOException {
        JsonNode words = game.json("assets/minecraft/lang/en_us.json");
        ObjectNode names = index.putObject("names");
        for (var item : items.properties()) {
            String name = words.path("item.minecraft." + item.getKey()).asString(words.path("block.minecraft." + item.getKey()).asString(""));
            if (!name.isEmpty() && !name.equals(simple(item.getKey()))) names.put(item.getKey(), name);
        }
        ObjectNode enchantments = index.putObject("enchantments");
        for (JsonNode one : game.json("data/minecraft/tags/enchantment/tooltip_order.json").path("values")) {
            String name = Game.plain(one.asString());
            enchantments.putArray(name).add(words.path("enchantment.minecraft." + name).asString(simple(name))).add(game.json("data/minecraft/enchantment/" + name + ".json").path("max_level").asInt(1));
        }
    }

    static String simple(String name) {
        var out = new StringBuilder();
        for (String word : name.split("_")) if (!word.isEmpty()) out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        return out.toString();
    }

    // The rest

    /** The game adds it to the picture multiplied by itself, at three quarters of its strength. */
    private static BufferedImage glint(BufferedImage from) {
        var out = new BufferedImage(from.getWidth(), from.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < out.getHeight(); y++) for (int x = 0; x < out.getWidth(); x++) {
            int p = from.getRGB(x, y), all = 0xff;
            for (int shift = 16; shift >= 0; shift -= 8) all = all << 8 | (int) Math.round(Math.pow((p >> shift & 255) * 0.75, 2) / 255);
            out.setRGB(x, y, all);
        }
        return out;
    }

    /** The game's own letters, with how wide each one is. */
    private void letters(ArrayNode fonts, Shelf shelf) throws IOException {
        for (JsonNode font : game.json("assets/minecraft/font/include/default.json").path("providers")) {
            if (!font.path("type").asString().equals("bitmap")) continue;
            String file = Game.plain(font.path("file").asString());
            if (file.contains("accented")) continue;
            BufferedImage image = game.picture(file.substring(0, file.length() - 4));
            JsonNode rows = font.path("chars");
            int[][] chars = new int[rows.size()][];
            for (int i = 0; i < chars.length; i++) chars[i] = rows.get(i).asString().codePoints().toArray();
            int w = image.getWidth() / chars[0].length, h = image.getHeight() / chars.length;
            var white = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) if (image.getRGB(x, y) >>> 24 > 0) white.setRGB(x, y, -1);
            ObjectNode out = fonts.addObject().put("w", w).put("h", h).put("up", font.path("ascent").asInt());
            out.set("at", shelf.add(white));
            ArrayNode lines = out.putArray("rows"), wide = out.putArray("widths");
            for (int row = 0; row < chars.length; row++) {
                var widths = new StringBuilder();
                for (int col = 0; col < chars[row].length; col++) widths.append(Integer.toHexString(width(white, col * w, row * h, w, h)));
                lines.add(rows.get(row).asString());
                wide.add(widths.toString());
            }
        }
    }

    private static int width(BufferedImage image, int x, int y, int w, int h) {
        for (int i = w - 1; i >= 0; i--) for (int j = 0; j < h; j++) if (image.getRGB(x + i, y + j) >>> 24 > 0) return i + 1;
        return 0;
    }

    private static int[] edge(BufferedImage i) {
        int left = i.getWidth(), top = i.getHeight(), right = -1, bottom = -1;
        for (int y = 0; y < i.getHeight(); y++) for (int x = 0; x < i.getWidth(); x++) if (i.getRGB(x, y) >>> 24 > 0) {
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
        }
        return right < 0 ? null : new int[]{left, top, right - left + 1, bottom - top + 1};
    }

    private BufferedImage sheet() {
        var out = new BufferedImage(ACROSS * FLAT, (flats.size() + ACROSS - 1) / ACROSS * FLAT, BufferedImage.TYPE_INT_ARGB);
        var g = out.createGraphics();
        for (int i = 0; i < flats.size(); i++) g.drawImage(flats.get(i), i % ACROSS * FLAT, i / ACROSS * FLAT, null);
        g.dispose();
        return out;
    }

    /** Pictures of all sizes, row by row, with room between them. */
    private static final class Shelf {
        private static final int WIDTH = 1024;
        private final List<BufferedImage> images = new ArrayList<>();
        private final List<int[]> places = new ArrayList<>();
        private int x, y, high;

        ArrayNode add(BufferedImage image) {
            if (x + image.getWidth() > WIDTH) {
                x = 0;
                y += high + 1;
                high = 0;
            }
            images.add(image);
            places.add(new int[]{x, y});
            ArrayNode at = Game.JSON.createArrayNode().add(x).add(y).add(image.getWidth()).add(image.getHeight());
            x += image.getWidth() + 1;
            high = Math.max(high, image.getHeight());
            return at;
        }

        BufferedImage image() {
            var out = new BufferedImage(WIDTH, y + high, BufferedImage.TYPE_INT_ARGB);
            var g = out.createGraphics();
            for (int i = 0; i < images.size(); i++) g.drawImage(images.get(i), places.get(i)[0], places.get(i)[1], null);
            g.dispose();
            return out;
        }
    }

    private static byte[] png(BufferedImage image) throws IOException {
        var writer = ImageIO.getImageWritersByFormatName("png").next();
        var how = writer.getDefaultWriteParam();
        how.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        how.setCompressionQuality(0);
        var bytes = new ByteArrayOutputStream();
        try (var out = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(out);
            writer.write(null, new IIOImage(image, null, null), how);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    private static void put(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        var entry = new ZipEntry(name);
        // The same game always gives the same file.
        entry.setTime(315_619_200_000L);
        zip.putNextEntry(entry);
        zip.write(bytes);
        zip.closeEntry();
    }
}
