package dev.chxis.stashfinder.flight;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import dev.chxis.stashfinder.core.Vec2;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The way for Zenith Pilot to read a pattern that Chxis Tools saved. Never changes or moves the file.
 *
 * @param box      the area for a box pattern, otherwise null
 * @param finished whether that box is searched, so the lanes are beside it now
 */
public record PatternFile(Pattern pattern, Box box, long leg, Vec2 spot, boolean finished) {
    /** What is wrong with a file, in words for people. */
    public static final class Unusable extends Exception {
        Unusable(String why) { super(why); }
    }

    public static PatternFile read(Path file) throws IOException, Unusable {
        SavedPattern s;
        try {
            s = new Gson().fromJson(Files.readString(file), SavedPattern.class);
        } catch (JsonParseException | CharacterCodingException e) {
            throw new Unusable("The file is damaged or isn't a pattern.");
        }
        if (s == null || s.pattern() == null) throw new Unusable("The file is damaged or isn't a pattern.");
        if (s.version() != SavedPattern.VERSION) throw new Unusable("The file has version " + s.version() + ", and only version " + SavedPattern.VERSION + " can be read.");
        Pattern p = s.pattern();
        boolean box = p.kind() == Pattern.Kind.BOX;
        if (p.kind() == null || p.first() == null || !finite(p.start()) || !finite(s.spot()) || s.leg() < 0 || p.laneLength() <= 0 || p.gapChunks() < 0
                || box != (s.box() != null) || box && !s.box().valid()) {
            throw new Unusable("Parts of the pattern are missing or make no sense.");
        }
        if (p.gapChunks() == 0) {
            throw new Unusable(box ? "This box was never started, because its gap wasn't measured yet. Start it here with: pilot box " + s.box().left() * 16 + " "
                    + s.box().top() * 16 + " " + (s.box().right() * 16 + 15) + " " + (s.box().bottom() * 16 + 15) : "The pattern has no gap.");
        }
        return new PatternFile(p, s.box(), s.leg(), s.spot(), s.finished());
    }

    private static boolean finite(Vec2 v) { return v != null && Double.isFinite(v.x()) && Double.isFinite(v.z()); }
}
