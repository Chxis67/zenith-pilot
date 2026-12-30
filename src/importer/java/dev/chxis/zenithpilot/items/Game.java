package dev.chxis.zenithpilot.items;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipFile;

/** The models and pictures in the jar of an installed game. Only reads it. */
final class Game implements AutoCloseable {
    static final ObjectMapper JSON = new ObjectMapper();

    private final ZipFile jar;
    private final Map<String, BufferedImage> pictures = new HashMap<>();
    /** Pictures that the game itself makes from a gray one and a palette, such as armor trims. */
    private final Map<String, String[]> colored = new HashMap<>();
    private String paletteKey;

    Game(java.io.File file) throws IOException {
        jar = new ZipFile(file);
        for (JsonNode source : json("assets/minecraft/atlases/items.json").path("sources")) {
            if (!plain(source.path("type").asString("")).equals("paletted_permutations")) continue;
            paletteKey = plain(source.path("palette_key").asString());
            for (JsonNode texture : source.path("textures")) for (var palette : source.path("permutations").properties()) {
                String name = plain(texture.asString());
                colored.put(name + "_" + palette.getKey(), new String[]{name, plain(palette.getValue().asString())});
            }
        }
    }

    static String plain(String name) { return name.startsWith("minecraft:") ? name.substring(10) : name; }

    boolean has(String path) { return jar.getEntry(path) != null; }

    JsonNode json(String path) throws IOException {
        try (InputStream in = open(path)) {
            return JSON.readTree(in.readAllBytes());
        }
    }

    private InputStream open(String path) throws IOException {
        var entry = jar.getEntry(path);
        if (entry == null) throw new IOException("The jar has no " + path);
        return jar.getInputStream(entry);
    }

    Iterable<String> items() {
        return jar.stream().map(e -> e.getName()).filter(n -> n.startsWith("assets/minecraft/items/") && n.endsWith(".json"))
            .map(n -> n.substring(23, n.length() - 5)).sorted().toList();
    }

    /** The whole file. */
    BufferedImage picture(String name) throws IOException {
        BufferedImage known = pictures.get(name);
        if (known != null) return known;
        BufferedImage read;
        String[] made = colored.get(name);
        if (made != null) read = recolored(picture(made[0]), picture(paletteKey), picture(made[1]));
        else try (InputStream in = open("assets/minecraft/textures/" + name + ".png")) {
            BufferedImage raw = ImageIO.read(in);
            read = new BufferedImage(raw.getWidth(), raw.getHeight(), BufferedImage.TYPE_INT_ARGB);
            boolean gray = raw.getColorModel().getNumColorComponents() == 1;
            for (int y = 0; y < raw.getHeight(); y++) for (int x = 0; x < raw.getWidth(); x++) {
                // Java brightens gray pictures when it's asked for their colors.
                read.setRGB(x, y, gray ? raw.getRGB(x, y) & 0xff000000 | raw.getRaster().getSample(x, y, 0) * 0x10101 : raw.getRGB(x, y));
            }
        }
        pictures.put(name, read);
        return read;
    }

    /** Only the first picture of one that moves. */
    BufferedImage still(String name) throws IOException {
        BufferedImage all = picture(name);
        return has("assets/minecraft/textures/" + name + ".png.mcmeta") && all.getHeight() > all.getWidth() ? all.getSubimage(0, 0, all.getWidth(), all.getWidth()) : all;
    }

    private static BufferedImage recolored(BufferedImage gray, BufferedImage from, BufferedImage to) {
        var out = new BufferedImage(gray.getWidth(), gray.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < gray.getHeight(); y++) for (int x = 0; x < gray.getWidth(); x++) {
            int p = gray.getRGB(x, y), color = p;
            for (int i = 0; i < from.getWidth(); i++) if ((from.getRGB(i, 0) & 0xffffff) == (p & 0xffffff)) color = to.getRGB(i, 0);
            if (p >>> 24 != 0) out.setRGB(x, y, p & 0xff000000 | color & 0xffffff);
        }
        return out;
    }

    @Override public void close() throws IOException { jar.close(); }
}
