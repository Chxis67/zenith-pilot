package dev.chxis.zenithpilot.items;

import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntUnaryOperator;

/** A model with everything it takes from its parents. */
final class Model {
    private static final int[][][] CORNERS = {
        // Which end of x, y and z each corner is at. Down, up, north, south, west, east.
        {{0, 0, 1}, {0, 0, 0}, {1, 0, 0}, {1, 0, 1}}, {{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}}, {{1, 1, 0}, {1, 0, 0}, {0, 0, 0}, {0, 1, 0}},
        {{0, 1, 1}, {0, 0, 1}, {1, 0, 1}, {1, 1, 1}}, {{0, 1, 0}, {0, 0, 0}, {0, 0, 1}, {0, 1, 1}}, {{1, 1, 1}, {1, 0, 1}, {1, 0, 0}, {1, 1, 0}}};
    private static final String[] SIDES = {"down", "up", "north", "south", "west", "east"};

    final Map<String, String> textures = new HashMap<>();
    /** Null for flat ones. */
    JsonNode elements;
    private JsonNode display;
    /** Light from the side, as blocks have. */
    boolean side = true;
    boolean flat;

    static Model read(Game game, String name) throws IOException {
        Model m = new Model();
        boolean light = false;
        for (String at = Game.plain(name); at != null; ) {
            if (at.equals("builtin/generated")) {
                m.flat = m.elements == null;
                break;
            }
            JsonNode json = game.json("assets/minecraft/models/" + at + ".json");
            for (var t : json.path("textures").properties()) m.textures.putIfAbsent(t.getKey(), t.getValue().asString());
            if (m.elements == null && json.has("elements")) m.elements = json.get("elements");
            if (m.display == null && json.path("display").has("gui")) m.display = json.path("display").get("gui");
            if (!light && json.has("gui_light")) {
                light = true;
                m.side = json.get("gui_light").asString().equals("side");
            }
            at = json.has("parent") ? Game.plain(json.get("parent").asString()) : null;
        }
        return m;
    }

    String texture(String name) {
        for (int i = 0; i < 20 && name != null && name.startsWith("#"); i++) name = textures.get(name.substring(1));
        return name == null ? null : Game.plain(name);
    }

    private double display(String what, int axis, double usual) { return display == null ? usual : display.path(what).path(axis).asDouble(usual); }
    boolean moved() { return display != null; }
    int down() { return (int) -display("translation", 1, 0); }

    /** From the model's own place to the slot's, where the middle is 0, 0. */
    Turn turn() {
        return Turn.NONE.move(display("translation", 0, 0) / 16, display("translation", 1, 0) / 16, display("translation", 2, 0) / 16)
            .x(Math.toRadians(display("rotation", 0, 0))).y(Math.toRadians(display("rotation", 1, 0))).z(Math.toRadians(display("rotation", 2, 0)))
            .scale(display("scale", 0, 1), display("scale", 1, 1), display("scale", 2, 1)).move(-0.5, -0.5, -0.5);
    }

    /** @param tints the color for each number in the model, or -1 */
    void addTo(Scene scene, Game game, IntUnaryOperator tints) throws IOException {
        if (elements == null) return;
        Turn slot = turn();
        for (JsonNode e : elements) {
            double[][] ends = new double[2][3];
            for (int i = 0; i < 3; i++) {
                ends[0][i] = e.path("from").path(i).asDouble();
                ends[1][i] = e.path("to").path(i).asDouble();
            }
            Turn turn = slot.scale(1 / 16.0, 1 / 16.0, 1 / 16.0);
            JsonNode r = e.path("rotation");
            if (r.isObject()) turn = turned(turn, r);
            for (int s = 0; s < 6; s++) {
                JsonNode f = e.path("faces").path(SIDES[s]);
                if (!f.isObject()) continue;
                String slotName = f.path("texture").asString(), name = texture(slotName.startsWith("#") ? slotName : "#" + slotName);
                if (name == null) continue;
                double[] uv = uv(f, s, ends);
                double[][] corners = new double[4][], on = new double[4][];
                int first = f.path("rotation").asInt(0) / 90;
                for (int i = 0; i < 4; i++) {
                    int[] c = CORNERS[s][i];
                    corners[i] = new double[]{ends[c[0]][0], ends[c[1]][1], ends[c[2]][2]};
                    int at = (i + first) % 4;
                    on[i] = new double[]{uv[at < 2 ? 0 : 2] / 16, uv[at == 0 || at == 3 ? 1 : 3] / 16};
                }
                scene.face(turn, corners, on, Scene.Texture.of(game.still(name)), f.has("tintindex") ? tints.applyAsInt(f.get("tintindex").asInt()) : -1);
            }
        }
    }

    private static Turn turned(Turn turn, JsonNode r) {
        double x = r.path("origin").path(0).asDouble(), y = r.path("origin").path(1).asDouble(), z = r.path("origin").path(2).asDouble(), a = Math.toRadians(r.path("angle").asDouble());
        String axis = r.path("axis").asString();
        double wide = r.path("rescale").asBoolean(false) ? 1 / Math.cos(a) : 1;
        turn = turn.move(x, y, z);
        turn = switch (axis) {
            case "x" -> turn.x(a).scale(1, wide, wide);
            case "y" -> turn.y(a).scale(wide, 1, wide);
            default -> turn.z(a).scale(wide, wide, 1);
        };
        return turn.move(-x, -y, -z);
    }

    private static double[] uv(JsonNode face, int side, double[][] e) {
        JsonNode own = face.path("uv");
        if (own.isArray()) return new double[]{own.get(0).asDouble(), own.get(1).asDouble(), own.get(2).asDouble(), own.get(3).asDouble()};
        double[] a = e[0], b = e[1];
        return switch (side) {
            case 0 -> new double[]{a[0], 16 - b[2], b[0], 16 - a[2]};
            case 1 -> new double[]{a[0], a[2], b[0], b[2]};
            case 2 -> new double[]{16 - b[0], 16 - b[1], 16 - a[0], 16 - a[1]};
            case 3 -> new double[]{a[0], 16 - b[1], b[0], 16 - a[1]};
            case 4 -> new double[]{a[2], 16 - b[1], b[2], 16 - a[1]};
            default -> new double[]{16 - b[2], 16 - b[1], 16 - a[2], 16 - a[1]};
        };
    }
}
