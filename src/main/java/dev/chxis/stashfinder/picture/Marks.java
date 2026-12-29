package dev.chxis.stashfinder.picture;

import dev.chxis.stashfinder.core.Vec2;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

/**
 * What goes on top of a map.
 *
 * @param west   the block at the left edge
 * @param north  the block at the top edge
 * @param pixels per block
 */
record Marks(double west, double north, double pixels, Vec2 middle, Vec2 player, List<Vec2> path, List<Vec2> branches) {
    /** Points of the path further apart than this were not flown in one go. */
    private static final double JUMP = 400;

    byte[] png(BufferedImage image, boolean withPath) throws IOException {
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            // A dark edge keeps the path visible on snow.
            if (withPath) for (boolean edge : new boolean[]{true, false}) {
                g.setStroke(new BasicStroke(edge ? 5 : 2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(edge ? new Color(0, 0, 0, 130) : Color.WHITE);
                Vec2 last = null;
                for (Vec2 p : path) {
                    line(g, last, p);
                    last = p;
                }
                line(g, last, player);
            }
            for (Vec2 b : branches) dot(g, b, 6, new Color(0x3B82F6));
            dot(g, player, 7, Color.WHITE);
            dot(g, middle, 5, new Color(0xFACC15));
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        // In memory, because the default writes a temporary file.
        try (var out = new MemoryCacheImageOutputStream(bytes)) {
            if (!ImageIO.write(image, "png", out)) throw new IOException("No PNG writer");
        }
        return bytes.toByteArray();
    }

    private void line(Graphics2D g, Vec2 a, Vec2 b) {
        if (a != null && a.distance(b) <= JUMP) g.draw(new Line2D.Double(x(a), y(a), x(b), y(b)));
    }

    private void dot(Graphics2D g, Vec2 at, double r, Color color) {
        g.setColor(Color.BLACK);
        g.fill(new Ellipse2D.Double(x(at) - r - 1.5, y(at) - r - 1.5, 2 * r + 3, 2 * r + 3));
        g.setColor(color);
        g.fill(new Ellipse2D.Double(x(at) - r, y(at) - r, 2 * r, 2 * r));
    }

    private double x(Vec2 at) { return (at.x() - west) * pixels; }
    private double y(Vec2 at) { return (at.z() - north) * pixels; }
}
