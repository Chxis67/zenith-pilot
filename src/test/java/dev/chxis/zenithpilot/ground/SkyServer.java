package dev.chxis.zenithpilot.ground;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** {@link SkySim} for someone who only knows packets and block names: the module itself in a fake client. */
public final class SkyServer {
    public static final int OBSIDIAN = 64, FILLER = 64;
    private final SkySim sim;
    private final Set<Cell> known = new HashSet<>();
    private final Map<Integer, Integer> sequences = new HashMap<>();

    /** @param ms the way there and back again, each */
    public SkyServer(Blocks land, long seed, int ms) {
        sim = new SkySim(land, new Random(seed));
        sim.msUp = sim.msDown = ms;
        sim.bag.put(Stuff.OBSIDIAN, OBSIDIAN);
        sim.bag.put(Stuff.FILLER, FILLER);
    }

    public void start(double x, double y, double z, double vx, double vy, double vz) { sim.start(x, y, z, vx, vy, vz, 0); }
    public void frame(Frame f) { sim.frame = f; }

    public void click(int x, int y, int z, int side, double cx, double cy, double cz, String item, int sequence) {
        sim.hand = item.equals("obsidian") ? Stuff.OBSIDIAN : item.equals("flint_and_steel") ? Stuff.LIGHTER : Stuff.FILLER;
        Cell on = new Cell(x, y, z);
        Side s = Side.values()[side];
        boolean air = sim.at(on) == Kind.AIR;
        Cell put = air || sim.hand == Stuff.LIGHTER ? null : on.to(s);
        sim.click(new Reach.Spot(on, s, x + cx, y + cy, z + cz), put, Kind.BLOCK);
        sequences.put(sim.sequence(), sequence);
        known.add(put == null ? on : put);
    }

    /** @param opens whether it presses jump to start the elytra */
    public void tick(float yaw, float pitch, boolean forward, boolean jump, boolean sneak, int[] dig, boolean opens) {
        if (opens && !sim.gliding && !sim.onGround) sim.run(new Lander.Look(yaw, pitch));
        else sim.run(new Act(yaw, pitch, forward, jump, sneak, dig == null ? null : new Cell(dig[0], dig[1], dig[2])));
    }

    /** A tick in which the account doesn't move, because the land isn't loaded for it. */
    public void stands() { sim.pass(); }

    /** Somebody pushed it off, or the server put it there. */
    /** Something hits it: it goes that far, or until there is a block in the way. */
    public void push(double dx, double dy, double dz) {
        double x = x(), y = y(), z = z();
        for (int i = 0; i < 40; i++) if (sim.room(x, y + dy / 40, z)) y += dy / 40;
        for (int i = 0; i < 40; i++) {
            if (sim.room(x + dx / 40, y, z)) x += dx / 40;
            if (sim.room(x, y, z + dz / 40)) z += dz / 40;
        }
        put(x, y, z);
        sim.pushedUntil = sim.tick + 4;
    }

    public void put(double x, double y, double z) {
        sim.start(x, y, z, 0, 0, 0, 0);
        sim.onGround = false;
    }
    /** As long as one with three powder burns. */
    public void rocket() { boost = 40 + sim.random.nextInt(6) + sim.random.nextInt(7); }
    public int boost;
    public void boost() {
        if (boost <= 0) return;
        boost--;
        if (!sim.gliding) return;
        double yaw = Math.toRadians(sim.g.yaw), pitch = Math.toRadians(sim.g.pitch), lx = -Math.sin(yaw) * Math.cos(pitch), ly = -Math.sin(pitch), lz = Math.cos(yaw) * Math.cos(pitch);
        sim.g.vx += lx * 0.1 + (lx * 1.5 - sim.g.vx) * 0.5;
        sim.g.vy += ly * 0.1 + (ly * 1.5 - sim.g.vy) * 0.5;
        sim.g.vz += lz * 0.1 + (lz * 1.5 - sim.g.vz) * 0.5;
    }

    public double x() { return sim.x(); }
    public double y() { return sim.y(); }
    public double z() { return sim.z(); }
    public double vx() { return sim.vx(); }
    public double vy() { return sim.vy(); }
    public double vz() { return sim.vz(); }
    public float yaw() { return sim.yaw(); }
    public float pitch() { return sim.pitch(); }
    public boolean onGround() { return sim.onGround; }
    public boolean gliding() { return sim.gliding; }
    public boolean sneaks() { return sim.sneak; }
    public int obsidian() { return sim.bag.get(Stuff.OBSIDIAN); }
    public int filler() { return sim.bag.get(Stuff.FILLER); }
    public int answered() { return sequences.getOrDefault(sim.answered, 0); }
    /** The worst of what went wrong, or an empty string. */
    public String wrong() { return sim.wrong + (sim.ownWay > 0 ? " in its own way" : "") + (sim.damage > 0 ? " hurt " + sim.damage : ""); }
    public int airClicks() { return sim.airClicks; }
    /** Clicks in the air at a side it could not see, or without looking there. */
    public int unseen() { return sim.unseen + sim.unlooked; }
    public void refuse(int first) { sim.firstRefused = first; }

    /** What the account sees now where anything was ever clicked or changed. */
    public Map<Cell, String> blocks() {
        known.addAll(sim.seen.keySet());
        var all = new HashMap<Cell, String>();
        for (Cell c : known) all.put(c, switch (sim.at(c)) {
            case OBSIDIAN -> "obsidian";
            case PORTAL -> "nether_portal";
            case FIRE -> "fire";
            case AIR -> "air";
            case BLOCK -> "netherrack";
            default -> "stone";
        });
        return all;
    }
}
