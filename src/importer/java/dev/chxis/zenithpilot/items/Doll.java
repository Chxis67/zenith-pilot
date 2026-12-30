package dev.chxis.zenithpilot.items;

import dev.chxis.zenithpilot.items.Shapes.Sheet;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** The figure beside the armor slots, and each piece of armor for it as a picture of its own to put on top. */
final class Doll {
    private static final Map<String, String> METALS = new TreeMap<>(Map.of("netherite", "netherite", "diamond", "diamond", "golden", "gold", "iron", "iron", "chainmail", "chainmail", "copper", "copper", "leather", "leather", "turtle", "turtle_scute"));
    private static final int LEATHER = 0xA06540;

    private final Game game;
    private final int size;
    private Shapes shapes;
    private Turn body, head;

    Doll(Game game, int size) {
        this.game = game;
        this.size = size;
    }

    private Scene begin(boolean dressed) throws IOException {
        Scene scene = Scene.player();
        shapes = new Shapes(scene, game);
        body = Turn.NONE.move(0, -0.9625, 0).x(0.05).y(0.3).scale(1, -1, -1).scale(0.9375, 0.9375, 0.9375).move(0, -1.501, 0);
        head = body.y(-0.15).x(0.12);
        if (!dressed) return scene;
        Sheet s = sheet(game.picture("entity/player/wide/steve"), 64);
        shapes.box(head, s, 0, 0, -4, -8, -4, 8, 8, 8);
        shapes.box(head, s, 32, 0, -4, -8, -4, 8, 8, 8, 0.5, false);
        trunk(s, 16, 16, 0);
        trunk(s, 16, 32, 0.25);
        shapes.box(Shapes.part(body, -5, 2, 0), s, 40, 16, -3, -2, -2, 4, 12, 4);
        shapes.box(Shapes.part(body, 5, 2, 0), s, 32, 48, -1, -2, -2, 4, 12, 4);
        shapes.box(Shapes.part(body, -1.9, 12, 0), s, 0, 16, -2, 0, -2, 4, 12, 4);
        shapes.box(Shapes.part(body, 1.9, 12, 0), s, 16, 48, -2, 0, -2, 4, 12, 4);
        return scene;
    }

    private static Sheet sheet(BufferedImage image, int height) { return new Sheet(Scene.Texture.of(image), 64, height); }
    private void trunk(Sheet s, int u, int v, double more) { shapes.box(body, s, u, v, -4, 0, -2, 8, 12, 4, more, false); }

    private void legs(Sheet s, double more) {
        shapes.box(Shapes.part(body, -1.9, 12, 0), s, 0, 16, -2, 0, -2, 4, 12, 4, more, false);
        shapes.box(Shapes.part(body, 1.9, 12, 0), s, 0, 16, -2, 0, -2, 4, 12, 4, more, true);
    }

    private void wear(String piece, Sheet s) {
        switch (piece) {
            case "helmet" -> {
                shapes.box(head, s, 0, 0, -4, -8, -4, 8, 8, 8, 1, false);
                shapes.box(head, s, 32, 0, -4, -8, -4, 8, 8, 8, 1.5, false);
            }
            case "chestplate" -> {
                trunk(s, 16, 16, 1);
                shapes.box(Shapes.part(body, -5, 2, 0), s, 40, 16, -3, -2, -2, 4, 12, 4, 1, false);
                shapes.box(Shapes.part(body, 5, 2, 0), s, 40, 16, -1, -2, -2, 4, 12, 4, 1, true);
            }
            case "leggings" -> {
                trunk(s, 16, 16, 0.5);
                legs(s, 0.4);
            }
            default -> legs(s, 0.9);
        }
    }

    /** By the name of the item. The figure itself has no name. */
    Map<String, BufferedImage> pictures() throws IOException {
        var all = new LinkedHashMap<String, BufferedImage>();
        all.put("", begin(true).draw(49 * size, 70 * size));
        Scene wings = begin(true);
        wings.hideSoFar();
        Sheet s = sheet(game.picture("entity/equipment/wings/elytra"), 32);
        Turn back = body.move(0, 0, 0.125);
        shapes.box(Shapes.part(back, 5, 0, 0).z(-Math.PI / 12).x(Math.PI / 12), s, 22, 0, -10, 0, 0, 10, 20, 2, 1, false);
        shapes.box(Shapes.part(back, -5, 0, 0).z(Math.PI / 12).x(Math.PI / 12), s, 22, 0, 0, 0, 0, 10, 20, 2, 1, true);
        all.put("elytra", wings.draw(49 * size, 70 * size));
        for (var metal : METALS.entrySet()) for (String piece : new String[]{"helmet", "chestplate", "leggings", "boots"}) {
            String name = metal.getKey() + "_" + piece, folder = "entity/equipment/humanoid" + (piece.equals("leggings") ? "_leggings/" : "/");
            if (!game.has("assets/minecraft/items/" + name + ".json")) continue;
            BufferedImage texture = game.picture(folder + metal.getValue());
            if (metal.getKey().equals("leather")) texture = leather(texture, game.picture(folder + "leather_overlay"));
            Scene scene = begin(true);
            scene.hideSoFar();
            wear(piece, sheet(texture, 32));
            all.put(name, scene.draw(49 * size, 70 * size));
        }
        return all;
    }

    private static BufferedImage leather(BufferedImage dyed, BufferedImage plain) {
        var out = new BufferedImage(dyed.getWidth(), dyed.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < out.getHeight(); y++) for (int x = 0; x < out.getWidth(); x++) {
            int over = plain.getRGB(x, y);
            out.setRGB(x, y, over >>> 24 > 0 ? over : ItemPackMaker.tinted(dyed.getRGB(x, y), LEATHER));
        }
        return out;
    }
}
