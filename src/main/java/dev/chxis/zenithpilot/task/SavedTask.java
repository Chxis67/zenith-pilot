package dev.chxis.zenithpilot.task;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.follow.TrailBrain;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** What one account was told to do and how far it got, as JSON. */
final class SavedTask {
    static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int VERSION = 1;

    int version = VERSION;
    String dimension;

    /** A pattern, when there are legs. */
    Legs legs;
    Vec2 spot;
    boolean arriving, done;

    /** A place, when there is a target. */
    Vec2 target;
    boolean circle, arrived;
    float yaw;

    /** Following a trail. The memory of the last one stays when something else is flown. */
    boolean trail;
    TrailBrain.Memory memory;
    String trailDimension;
    boolean leaveZigzags;

    /** When it was told to do this, or 0 when that isn't known. */
    long since;

    /** A round around a find in the middle of it, or null. */
    Round.Saved round;

    boolean paused, loggedOut;
    /** Someone knows that the supplies probably won't last for this task. */
    boolean warned;
    /** Blocks from which on it chooses the nether. Null is the usual. */
    Integer netherFrom;
    /** When it logs in again by itself, or 0. */
    long backAt;
    /** Null when nobody chose one. */
    Integer height;
    /** Chunks the server sends to each side, 0 before that is known. */
    int side;
    /** Usual blocks per second. */
    double pace;
    /** Null is the usual. 0 is off. */
    Integer statusMinutes;
    /** New patterns also search what is searched already. Null is no. */
    Boolean searchAll;
    /** How long land counts as searched. Null is the usual, 0 is always. */
    Integer searchedMonths;

    /** An unreadable file is moved aside, not deleted. */
    static SavedTask load(Path file) throws IOException {
        if (Files.notExists(file)) return new SavedTask();
        try {
            SavedTask saved = GSON.fromJson(Files.readString(file), SavedTask.class);
            if (saved != null && saved.valid()) return saved;
        } catch (JsonParseException | java.nio.charset.CharacterCodingException e) {
            // Handled below.
        }
        Files.move(file, file.resolveSibling(file.getFileName() + ".damaged-" + System.currentTimeMillis()));
        return new SavedTask();
    }

    private boolean valid() {
        return version == VERSION && (legs == null || legs.valid() && finite(spot)) && (target == null || finite(target) && Float.isFinite(yaw))
                && (memory == null || TrailFlight.valid(memory)) && Double.isFinite(pace) && side >= 0;
    }

    static boolean finite(Vec2 v) { return v != null && Double.isFinite(v.x()) && Double.isFinite(v.z()); }
}
