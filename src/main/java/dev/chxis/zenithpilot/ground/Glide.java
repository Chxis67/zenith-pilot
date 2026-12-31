package dev.chxis.zenithpilot.ground;

/** The game's own movement with an elytra, one tick at a time. */
public final class Glide {
    public double x, y, z, vx, vy, vz;
    public float yaw, pitch;

    Glide copy() {
        Glide g = new Glide();
        g.x = x;
        g.y = y;
        g.z = z;
        g.vx = vx;
        g.vy = vy;
        g.vz = vz;
        g.yaw = yaw;
        g.pitch = pitch;
        return g;
    }

    void tick(boolean gliding) {
        if (gliding) glide();
        else {
            vx *= 0.91;
            vy = (vy - 0.08) * 0.98;
            vz *= 0.91;
        }
        x += vx;
        y += vy;
        z += vz;
    }

    private void glide() {
        double p = Math.toRadians(pitch), a = Math.toRadians(yaw), lx = -Math.sin(a) * Math.cos(p), lz = Math.cos(a) * Math.cos(p);
        double d = Math.hypot(lx, lz), speed = Math.hypot(vx, vz), h = Math.cos(p) * Math.cos(p);
        vy += 0.08 * (-1 + h * 0.75);
        if (vy < 0 && d > 0) {
            double i = vy * -0.1 * h;
            vx += lx * i / d;
            vy += i;
            vz += lz * i / d;
        }
        if (p < 0 && d > 0) {
            double i = speed * -Math.sin(p) * 0.04;
            vx -= lx * i / d;
            vy += i * 3.2;
            vz -= lz * i / d;
        }
        if (d > 0) {
            vx += (lx / d * speed - vx) * 0.1;
            vz += (lz / d * speed - vz) * 0.1;
        }
        vx *= 0.99F;
        vy *= 0.98F;
        vz *= 0.99F;
    }
}
