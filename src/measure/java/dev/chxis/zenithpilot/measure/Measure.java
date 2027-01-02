package dev.chxis.zenithpilot.measure;

import com.google.gson.GsonBuilder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Measures the version it was compiled against: file to write, name of the version, "quick" or "full", threads. Started by
 * tools/compare-versions.sh, which leaves out the parts that don't compile against an old version.
 */
public final class Measure {
    /** One part, in the package of what it flies, because most of that isn't public. */
    public interface Part { void measure(Numbers into, boolean quick); }

    static final List<String> PARTS = List.of("task.TrailMeasure", "task.PatternMeasure", "nether.NetherMeasure");

    public static void main(String[] a) throws Exception {
        Numbers numbers = new Numbers(a[1], a[2].equals("quick"), Integer.parseInt(a[3]));
        for (String name : PARTS) {
            Class<?> part;
            try {
                part = Class.forName("dev.chxis.zenithpilot." + name);
            } catch (ClassNotFoundException e) {
                numbers.cant.add(name.replaceAll(".*\\.|Measure", "").toLowerCase());
                continue;
            }
            ((Part) part.getDeclaredConstructor().newInstance()).measure(numbers, numbers.quick);
        }
        Files.writeString(Path.of(a[0]), new GsonBuilder().serializeSpecialFloatingPointValues().create().toJson(numbers));
    }
}
