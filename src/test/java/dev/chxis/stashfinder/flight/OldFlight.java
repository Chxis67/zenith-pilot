package dev.chxis.stashfinder.flight;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.zenithpilot.core.Course;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.DoubleSupplier;

/** A pattern flown and saved the way Chxis Tools does it. */
public final class OldFlight implements Course {
    private final Navigator navigator;
    private final Box box;
    private final DoubleSupplier yaw;

    public OldFlight(Pattern pattern, Box box, Vec2 at, DoubleSupplier yaw) {
        this.navigator = Navigator.begin(pattern, at);
        this.box = box;
        this.yaw = yaw;
    }

    public static Pattern pattern(Box box, Vec2 player, int gap) { return box.pattern(player, gap); }
    public static long legs(Box box, int gap) { return box.legs(gap); }

    @Override public float yaw(double x, double z, double blocksPerSecond) { return navigator.steer(new Vec2(x, z), (float) yaw.getAsDouble(), 1.5, 60); }
    @Override public String describe() { return "old"; }

    public long leg() { return navigator.leg(); }
    public Vec2 spot() { return navigator.spot(); }
    public double progress() { return navigator.pattern().progress(leg(), spot()); }

    public void save(Path file) throws IOException { saved().save(file); }

    public static void saveUnmeasured(Box box, Path file) throws IOException { SavedPattern.unmeasured(box, new Vec2(0, 0), true, 2).save(file); }

    private SavedPattern saved() {
        return new SavedPattern(SavedPattern.VERSION, navigator.pattern(), true, 2, navigator.leg(), navigator.spot(), navigator.distance(), box);
    }
}
