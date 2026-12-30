package dev.chxis.zenithpilot.items;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Draws faces the way the game draws them in a slot: from straight ahead, with its two lamps. */
final class Scene {
    /** Points measured in each direction for one in the picture. */
    private static final int FINE = 4;

    /** Pixels as ARGB. */
    record Texture(int width, int height, int[] pixels) {
        static Texture of(BufferedImage image) {
            return new Texture(image.getWidth(), image.getHeight(), image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth()));
        }

        int at(double u, double v) {
            int x = Math.clamp((int) Math.floor(u * width), 0, width - 1), y = Math.clamp((int) Math.floor(v * height), 0, height - 1);
            return pixels[y * width + x];
        }
    }

    /** Corners in the order of Minecraft's faces, counterclockwise from outside. Where they are on the picture goes from 0 to 1. */
    private record Face(double[][] corners, double[][] uv, Texture texture, double light, int tint) { }

    private final double[][] lamps;
    private final double width, height;
    private final List<Face> faces = new ArrayList<>();
    /** Faces before this one only hide what is behind them. */
    private int unseen;

    private Scene(double[][] lamps, double width, double height) {
        this.lamps = lamps;
        this.width = width;
        this.height = height;
    }

    /** One slot. @param side the light for blocks, else the one for flat things */
    static Scene slot(boolean side) {
        Turn lamp = side ? Turn.NONE.scale(1, -1, 1).y(1.0821041).x(3.2375858).y(-Math.PI / 8).x(Math.PI * 3 / 4) : Turn.NONE.y(-Math.PI / 8).x(Math.PI * 3 / 4);
        double length = Math.sqrt(0.2 * 0.2 + 1 + 0.7 * 0.7);
        return new Scene(new double[][]{lamp.direction(0.2 / length, 1 / length, -0.7 / length), lamp.direction(-0.2 / length, 1 / length, 0.7 / length)}, 1, 1);
    }

    /** The box with the player in it, as big as 49 by 70 of the game's pixels. */
    static Scene player() {
        double a = Math.sqrt(2.04), b = Math.sqrt(1.04);
        return new Scene(new double[][]{{0.2 / a, -1 / a, 1 / a}, {-0.2 / b, -1 / b, 0}}, 49 / 30.0, 70 / 30.0);
    }

    void hideSoFar() { unseen = faces.size(); }

    void face(Turn turn, double[][] corners, double[][] uv, Texture texture, int tint) {
        double[][] c = new double[4][];
        for (int i = 0; i < 4; i++) c[i] = turn.at(corners[i][0], corners[i][1], corners[i][2]);
        double[] a = {c[2][0] - c[0][0], c[2][1] - c[0][1], c[2][2] - c[0][2]}, b = {c[3][0] - c[1][0], c[3][1] - c[1][1], c[3][2] - c[1][2]};
        double nx = a[1] * b[2] - a[2] * b[1], ny = a[2] * b[0] - a[0] * b[2], nz = a[0] * b[1] - a[1] * b[0], length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        // Turned away.
        if (length < 1e-9 || nz / length < 1e-6) return;
        double light = 0;
        for (double[] lamp : lamps) light += Math.max(0, (lamp[0] * nx - lamp[1] * ny + lamp[2] * nz) / length);
        faces.add(new Face(c, uv, texture, Math.min(1, light * 0.6 + 0.4), tint));
    }

    BufferedImage draw(int w, int h) {
        int fw = w * FINE, fh = h * FINE;
        double[] depth = new double[fw * fh];
        Arrays.fill(depth, Double.NEGATIVE_INFINITY);
        int[] out = new int[fw * fh];
        // What can be looked through comes last, from the back to the front.
        for (int i = 0; i < faces.size(); i++) fill(faces.get(i), out, depth, fw, fh, true, i < unseen);
        var clear = new ArrayList<>(faces.subList(unseen, faces.size()));
        clear.sort((f, g) -> Double.compare(middle(f), middle(g)));
        for (Face f : clear) fill(f, out, depth, fw, fh, false, false);

        var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            long alpha = 0, r = 0, g = 0, b = 0;
            for (int j = 0; j < FINE; j++) for (int i = 0; i < FINE; i++) {
                int p = out[(y * FINE + j) * fw + x * FINE + i], a = p >>> 24;
                alpha += a;
                r += (long) a * (p >> 16 & 255);
                g += (long) a * (p >> 8 & 255);
                b += (long) a * (p & 255);
            }
            if (alpha > 0) image.setRGB(x, y, Math.round(alpha / (float) (FINE * FINE)) << 24 | Math.round(r / (float) alpha) << 16 | Math.round(g / (float) alpha) << 8 | Math.round(b / (float) alpha));
        }
        return image;
    }

    private static double middle(Face f) { return (f.corners[0][2] + f.corners[2][2]) / 2; }

    private void fill(Face f, int[] out, double[] depth, int w, int h, boolean solid, boolean hidden) {
        double[] sx = new double[4], sy = new double[4];
        for (int i = 0; i < 4; i++) {
            sx[i] = (f.corners[i][0] / width + 0.5) * w;
            sy[i] = (0.5 - f.corners[i][1] / height) * h;
        }
        for (int[] t : new int[][]{{0, 1, 2}, {0, 2, 3}}) {
            double x0 = sx[t[0]], y0 = sy[t[0]], x1 = sx[t[1]], y1 = sy[t[1]], x2 = sx[t[2]], y2 = sy[t[2]], area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0);
            if (Math.abs(area) < 1e-9) continue;
            int left = Math.max(0, (int) Math.min(x0, Math.min(x1, x2))), right = Math.min(w - 1, (int) Math.ceil(Math.max(x0, Math.max(x1, x2))));
            int top = Math.max(0, (int) Math.min(y0, Math.min(y1, y2))), bottom = Math.min(h - 1, (int) Math.ceil(Math.max(y0, Math.max(y1, y2))));
            for (int y = top; y <= bottom; y++) for (int x = left; x <= right; x++) {
                double px = x + 0.5, py = y + 0.5;
                double b = ((px - x0) * (y2 - y0) - (x2 - x0) * (py - y0)) / area, c = ((x1 - x0) * (py - y0) - (px - x0) * (y1 - y0)) / area, a = 1 - b - c;
                if (a < 0 || b < 0 || c < 0) continue;
                int at = y * w + x;
                double z = a * f.corners[t[0]][2] + b * f.corners[t[1]][2] + c * f.corners[t[2]][2];
                if (z <= depth[at] + (solid ? 0 : 1e-7)) continue;
                int p = f.texture.at(a * f.uv[t[0]][0] + b * f.uv[t[1]][0] + c * f.uv[t[2]][0], a * f.uv[t[0]][1] + b * f.uv[t[1]][1] + c * f.uv[t[2]][1]);
                int alpha = p >>> 24;
                if (solid ? alpha < 250 : alpha < 5 || alpha >= 250) continue;
                int color = shaded(p, f.tint, f.light);
                if (solid) {
                    depth[at] = z;
                    if (!hidden) out[at] = 0xff000000 | color;
                } else out[at] = over(alpha, color, out[at]);
            }
        }
    }

    private static int shaded(int p, int tint, double light) {
        int r = (int) Math.round((p >> 16 & 255) * (tint >> 16 & 255) / 255.0 * light), g = (int) Math.round((p >> 8 & 255) * (tint >> 8 & 255) / 255.0 * light);
        return r << 16 | g << 8 | (int) Math.round((p & 255) * (tint & 255) / 255.0 * light);
    }

    private static int over(int alpha, int color, int below) {
        double a = alpha / 255.0, under = (below >>> 24) / 255.0 * (1 - a), all = a + under;
        int out = (int) Math.round(all * 255) << 24;
        for (int shift = 16; shift >= 0; shift -= 8) out |= (int) Math.round(((color >> shift & 255) * a + (below >> shift & 255) * under) / all) << shift;
        return out;
    }
}
