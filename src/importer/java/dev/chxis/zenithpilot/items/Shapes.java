package dev.chxis.zenithpilot.items;

import tools.jackson.databind.JsonNode;

import java.awt.AlphaComposite;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Map;

/** What has no model file, because the game draws it in code: chests, shulker boxes, beds, heads and so on. */
final class Shapes {
    private static final double HALF = Math.PI / 2;
    static final Map<String, Integer> DYES = Map.ofEntries(Map.entry("white", 0xF9FFFE), Map.entry("orange", 0xF9801D), Map.entry("magenta", 0xC74EBD), Map.entry("light_blue", 0x3AB3DA),
        Map.entry("yellow", 0xFED83D), Map.entry("lime", 0x80C71F), Map.entry("pink", 0xF38BAA), Map.entry("gray", 0x474F52), Map.entry("light_gray", 0x9D9D97), Map.entry("cyan", 0x169C9C),
        Map.entry("purple", 0x8932B8), Map.entry("blue", 0x3C44AA), Map.entry("brown", 0x835432), Map.entry("green", 0x5E7C16), Map.entry("red", 0xB02E26), Map.entry("black", 0x1D1D21));

    private final Scene scene;
    private final Game game;

    Shapes(Scene scene, Game game) {
        this.scene = scene;
        this.game = game;
    }

    /** One part's own picture, and how big the sheet is that the numbers are for. */
    record Sheet(Scene.Texture texture, int width, int height) { }

    private Sheet sheet(String name, int width, int height) throws IOException { return new Sheet(Scene.Texture.of(game.picture(name)), width, height); }

    /** @return false if this kind isn't known here */
    boolean add(Turn at, JsonNode model) throws IOException {
        String kind = Game.plain(model.path("type").asString()), texture = Game.plain(model.path("texture").asString(""));
        switch (kind) {
            case "chest" -> {
                Sheet s = sheet("entity/chest/" + texture, 64, 64);
                box(at, s, 0, 19, 1, 0, 1, 14, 10, 14);
                Turn lid = part(at, 0, 9, 1);
                box(lid, s, 0, 0, 1, 0, 0, 14, 5, 14);
                box(lid, s, 0, 0, 7, -2, 14, 2, 4, 1);
            }
            case "shulker_box" -> {
                Sheet s = sheet("entity/shulker/" + texture, 64, 64);
                Turn in = part(at.move(0.5, 0.5, 0.5).scale(0.9995, 0.9995, 0.9995).scale(1, -1, -1).move(0, -1, 0), 0, 24, 0);
                box(in, s, 0, 28, -8, -8, -8, 16, 8, 16);
                box(in, s, 0, 0, -8, -16, -8, 16, 12, 16);
            }
            case "bed" -> bed(at, sheet("entity/bed/" + texture, 64, 64));
            case "banner" -> banner(at, DYES.get(model.path("color").asString()));
            case "shield" -> {
                Sheet s = sheet("entity/shield_base_nopattern", 64, 64);
                Turn in = at.scale(1, -1, -1);
                box(in, s, 0, 0, -6, -11, -2, 12, 22, 1);
                box(in, s, 26, 0, -1, -3, -1, 2, 6, 6);
            }
            case "conduit" -> box(at.move(0.5, 0.5, 0.5), sheet("entity/conduit/base", 32, 16), 0, 0, -3, -3, -3, 6, 6, 6);
            case "decorated_pot" -> pot(at);
            case "head", "player_head" -> head(at, kind.equals("head") ? model.path("kind").asString() : "player");
            default -> { return false; }
        }
        return true;
    }

    private void bed(Turn at, Sheet s) {
        for (int foot = 0; foot < 2; foot++) {
            Turn in = at.move(0, 0.5625, -foot).x(HALF).move(0.5, 0.5, 0.5).z(Math.PI).move(-0.5, -0.5, -0.5);
            box(in, s, 0, 22 * foot, 0, 0, 0, 16, 16, 6);
            if (foot == 0) {
                box(in.z(HALF).x(HALF), s, 50, 6, 0, 6, 0, 3, 3, 3);
                box(in.z(Math.PI).x(HALF), s, 50, 18, -16, 6, 0, 3, 3, 3);
            } else {
                box(in.x(HALF), s, 50, 0, 0, 6, -16, 3, 3, 3);
                box(in.z(3 * HALF).x(HALF), s, 50, 12, -16, 6, -16, 3, 3, 3);
            }
        }
    }

    private void banner(Turn at, int color) throws IOException {
        Turn in = at.move(0.5, 0, 0.5).scale(2 / 3.0, -2 / 3.0, -2 / 3.0);
        Sheet wood = sheet("entity/banner_base", 64, 64);
        box(in, wood, 44, 0, -1, -42, -1, 2, 42, 2);
        box(in, wood, 0, 42, -10, -44, -1, 20, 2, 2);
        BufferedImage cloth = game.picture("entity/banner/base"), dyed = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) dyed.setRGB(x, y, ItemPackMaker.tinted(cloth.getRGB(x, y), color));
        var all = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        var g = all.createGraphics();
        g.drawImage(game.picture("entity/banner_base"), 0, 0, null);
        g.setComposite(AlphaComposite.SrcOver);
        g.drawImage(dyed, 0, 0, null);
        g.dispose();
        box(part(in, 0, -44, 0), new Sheet(Scene.Texture.of(all), 64, 64), 0, 0, -10, 0, -2, 20, 40, 1);
    }

    private void pot(Turn at) throws IOException {
        Sheet base = sheet("entity/decorated_pot/decorated_pot_base", 32, 32), side = sheet("entity/decorated_pot/decorated_pot_side", 16, 16);
        Turn neck = part(at, 0, 37, 16).x(Math.PI);
        box(neck, base, 0, 0, 4, 17, 4, 8, 3, 8, -0.1, false);
        box(neck, base, 0, 5, 5, 20, 5, 6, 1, 6, 0.2, false);
        for (int y : new int[]{0, 16}) box(part(at, 1, y, 1), base, -14, 13, 0, 0, 0, 14, 0, 14);
        for (Turn in : new Turn[]{part(at, 15, 16, 1).z(Math.PI), part(at, 1, 16, 1).z(Math.PI).y(-HALF), part(at, 15, 16, 15).z(Math.PI).y(HALF), part(at, 1, 16, 15).x(Math.PI)}) {
            box(in, side, 1, 0, 0, 0, 0, 14, 16, 0);
        }
    }

    private void head(Turn at, String kind) throws IOException {
        Turn in = at.move(0.5, 0, 0.5).scale(-1, -1, 1);
        switch (kind) {
            case "dragon" -> {
                Sheet s = sheet("entity/enderdragon/dragon", 256, 256);
                Turn head = part(in, 0, -7.986666, 0).scale(0.75, 0.75, 0.75).y(Math.PI);
                box(head, s, 176, 44, -6, -1, -24, 12, 5, 16);
                box(head, s, 112, 30, -8, -8, -10, 16, 16, 16);
                for (int x : new int[]{-5, 3}) {
                    box(head, s, 0, 0, x, -12, -4, 2, 4, 6);
                    box(head, s, 112, 0, x, -3, -22, 2, 2, 4);
                }
                box(part(head, 0, 4, -8).x(0.2), s, 176, 65, -6, 0, -16, 12, 4, 16);
            }
            case "piglin" -> {
                Sheet s = sheet("entity/piglin/piglin", 64, 64);
                Turn head = in.y(Math.PI);
                box(head, s, 0, 0, -5, -8, -4, 10, 8, 8, -0.02, false);
                box(head, s, 31, 1, -2, -4, -5, 4, 4, 1);
                box(head, s, 2, 4, 2, -2, -5, 1, 2, 1);
                box(head, s, 2, 0, -3, -2, -5, 1, 2, 1);
                box(part(head, 4.5, -6, 0).z(-Math.PI / 6), s, 51, 6, 0, 0, -2, 1, 5, 4);
                box(part(head, -4.5, -6, 0).z(Math.PI / 6), s, 39, 6, -1, 0, -2, 1, 5, 4);
            }
            default -> {
                boolean tall = kind.equals("player") || kind.equals("zombie");
                String texture = switch (kind) {
                    case "player" -> "entity/player/wide/steve";
                    case "wither_skeleton" -> "entity/skeleton/wither_skeleton";
                    default -> "entity/" + kind + "/" + kind;
                };
                Sheet s = sheet(texture, 64, tall ? 64 : 32);
                Turn head = in.y(Math.PI);
                box(head, s, 0, 0, -4, -8, -4, 8, 8, 8);
                if (tall) box(head, s, 32, 0, -4, -8, -4, 8, 8, 8, 0.25, false);
            }
        }
    }

    /** Moves by sixteenths of a block. */
    static Turn part(Turn t, double x, double y, double z) { return t.move(x / 16, y / 16, z / 16); }

    void box(Turn t, Sheet s, int u, int v, double x, double y, double z, double dx, double dy, double dz) { box(t, s, u, v, x, y, z, dx, dy, dz, 0, false); }

    /** A box of an entity's model, in sixteenths. Its six sides lie unfolded on the sheet, from u, v on. */
    void box(Turn t, Sheet s, int u, int v, double x, double y, double z, double dx, double dy, double dz, double more, boolean mirror) {
        double x0 = (x - more) / 16, y0 = (y - more) / 16, z0 = (z - more) / 16, x1 = (x + dx + more) / 16, y1 = (y + dy + more) / 16, z1 = (z + dz + more) / 16;
        if (mirror) {
            double swap = x0;
            x0 = x1;
            x1 = swap;
        }
        boolean around = mirror != mirrored(t);
        double u0 = u, u1 = u + dz, u2 = u + dz + dx, u3 = u2 + dx, u4 = u2 + dz, u5 = u4 + dx, v0 = v, v1 = v + dz, v2 = v + dz + dy;
        double[] a = {x0, y0, z0}, b = {x1, y0, z0}, c = {x1, y1, z0}, d = {x0, y1, z0}, e = {x0, y0, z1}, f = {x1, y0, z1}, g = {x1, y1, z1}, h = {x0, y1, z1};
        side(t, s, around, u1, v0, u2, v1, f, e, a, b);
        side(t, s, around, u2, v1, u3, v0, c, d, h, g);
        side(t, s, around, u0, v1, u1, v2, a, e, h, d);
        side(t, s, around, u1, v1, u2, v2, b, a, d, c);
        side(t, s, around, u2, v1, u4, v2, f, b, c, g);
        side(t, s, around, u4, v1, u5, v2, e, f, g, h);
    }

    private void side(Turn t, Sheet s, boolean around, double u0, double v0, double u1, double v1, double[]... corners) {
        double w = s.width, h = s.height;
        double[][] uv = {{u1 / w, v0 / h}, {u0 / w, v0 / h}, {u0 / w, v1 / h}, {u1 / w, v1 / h}};
        if (around) {
            // Turned inside out by a scale below 0, so the corners go around the other way.
            corners = new double[][]{corners[3], corners[2], corners[1], corners[0]};
            uv = new double[][]{uv[3], uv[2], uv[1], uv[0]};
        }
        scene.face(t, corners, uv, s.texture, -1);
    }

    private static boolean mirrored(Turn t) {
        double[] a = t.direction(1, 0, 0), b = t.direction(0, 1, 0), c = t.direction(0, 0, 1);
        return a[0] * (b[1] * c[2] - b[2] * c[1]) - a[1] * (b[0] * c[2] - b[2] * c[0]) + a[2] * (b[0] * c[1] - b[1] * c[0]) < 0;
    }
}
