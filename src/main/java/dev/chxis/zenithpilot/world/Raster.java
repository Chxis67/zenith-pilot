package dev.chxis.zenithpilot.world;

/** Smooth lines and dots on an array of colours, so no graphics libraries are needed on the server. */
final class Raster {
    final int side;
    final int[] rgb;

    Raster(int side) {
        this.side = side;
        rgb = new int[side * side];
    }

    void line(double x1, double y1, double x2, double y2, double width, int color, double alpha) {
        double reach = width / 2 + 1;
        // Only the part inside the picture, since a line can start very far away.
        double from = 0, to = 1, dx = x2 - x1, dy = y2 - y1;
        double[] p = {-dx, dx, -dy, dy}, q = {x1 + reach, side + reach - x1, y1 + reach, side + reach - y1};
        for (int i = 0; i < 4; i++) {
            if (p[i] == 0) {
                if (q[i] < 0) return;
            } else if (p[i] < 0) from = Math.max(from, q[i] / p[i]);
            else to = Math.min(to, q[i] / p[i]);
        }
        if (from > to) return;
        double ax = x1 + from * dx, ay = y1 + from * dy, bx = x1 + to * dx, by = y1 + to * dy;
        boolean steep = Math.abs(dy) > Math.abs(dx);
        double a = steep ? ay : ax, b = steep ? by : bx, slope = steep ? dy == 0 ? 0 : dx / dy : dx == 0 ? 0 : dy / dx;
        double across = reach * 1.5;
        int first = (int) Math.floor(Math.min(a, b) - reach), last = (int) Math.ceil(Math.max(a, b) + reach);
        for (int i = Math.max(0, first); i <= Math.min(side - 1, last); i++) {
            double middle = steep ? ax + (i - ay) * slope : ay + (i - ax) * slope;
            for (int j = Math.max(0, (int) Math.floor(middle - across)); j <= Math.min(side - 1, (int) Math.ceil(middle + across)); j++) {
                int x = steep ? j : i, y = steep ? i : j;
                blend(x, y, color, alpha * Math.clamp(width / 2 + 0.5 - distance(x, y, ax, ay, bx, by), 0, 1));
            }
        }
    }

    void dot(double cx, double cy, double radius, int color) {
        for (int y = Math.max(0, (int) (cy - radius - 1)); y <= Math.min(side - 1, cy + radius + 1); y++) {
            for (int x = Math.max(0, (int) (cx - radius - 1)); x <= Math.min(side - 1, cx + radius + 1); x++) {
                blend(x, y, color, Math.clamp(radius + 0.5 - Math.hypot(x - cx, y - cy), 0, 1));
            }
        }
    }

    private void blend(int x, int y, int color, double alpha) {
        if (alpha > 0) rgb[y * side + x] = mix(color, rgb[y * side + x], alpha);
    }

    static int mix(int over, int under, double alpha) {
        int color = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            color |= (int) Math.round((over >> shift & 255) * alpha + (under >> shift & 255) * (1 - alpha)) << shift;
        }
        return color;
    }

    /** From a point to a line with two ends. */
    static double distance(double x, double y, double x1, double y1, double x2, double y2) {
        double dx = x2 - x1, dy = y2 - y1, length = dx * dx + dy * dy;
        double t = length == 0 ? 0 : Math.clamp(((x - x1) * dx + (y - y1) * dy) / length, 0, 1);
        return Math.hypot(x - x1 - t * dx, y - y1 - t * dy);
    }
}
