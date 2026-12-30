package dev.chxis.zenithpilot.fly;

import dev.chxis.zenithpilot.nether.NetherFlight.Fireball;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.zenith.Globals.CACHE;

/** Fireballs in sight. The server only tells every ten ticks where they are, and Zenith doesn't move them in between, so this does. */
final class Balls {
    private static final Set<EntityType> KINDS = Set.of(EntityType.FIREBALL, EntityType.SMALL_FIREBALL, EntityType.WITHER_SKULL);
    /** What it gets faster by in each tick, and what stays of the speed. */
    private static final double PUSH = 0.1, DRAG = 0.95;

    static final class Ball {
        private double sentX, sentY, sentZ, sentVx, sentVy, sentVz;
        private double x, y, z, vx, vy, vz;

        Ball(double x, double y, double z, double vx, double vy, double vz) { news(x, y, z, vx, vy, vz); }

        private void news(double x, double y, double z, double vx, double vy, double vz) {
            this.x = sentX = x;
            this.y = sentY = y;
            this.z = sentZ = z;
            this.vx = sentVx = vx;
            this.vy = sentVy = vy;
            this.vz = sentVz = vz;
        }

        /** One tick later, with what the server said last. */
        void tick(double x, double y, double z, double vx, double vy, double vz) {
            if (x != sentX || y != sentY || z != sentZ || vx != sentVx || vy != sentVy || vz != sentVz) {
                news(x, y, z, vx, vy, vz);
                return;
            }
            this.x += this.vx;
            this.y += this.vy;
            this.z += this.vz;
            double speed = Math.sqrt(this.vx * this.vx + this.vy * this.vy + this.vz * this.vz);
            if (speed < 1e-6) return;
            double faster = (1 + PUSH / speed) * DRAG;
            this.vx *= faster;
            this.vy *= faster;
            this.vz *= faster;
        }

        Fireball seen() { return new Fireball(x, y, z, vx, vy, vz); }
    }

    private final Map<Integer, Ball> all = new HashMap<>();

    void forget() { all.clear(); }

    List<Fireball> tick() {
        var here = new HashMap<Integer, Ball>();
        for (var e : CACHE.getEntityCache().getEntities().values()) {
            if (!KINDS.contains(e.getEntityType())) continue;
            Ball b = all.get(e.getEntityId());
            if (b == null) b = new Ball(e.getX(), e.getY(), e.getZ(), e.getVelX(), e.getVelY(), e.getVelZ());
            else b.tick(e.getX(), e.getY(), e.getZ(), e.getVelX(), e.getVelY(), e.getVelZ());
            here.put(e.getEntityId(), b);
        }
        all.clear();
        all.putAll(here);
        var seen = new ArrayList<Fireball>();
        for (Ball b : all.values()) seen.add(b.seen());
        return seen;
    }
}
