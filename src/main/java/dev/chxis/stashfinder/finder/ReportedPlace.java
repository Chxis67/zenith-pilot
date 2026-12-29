package dev.chxis.stashfinder.finder;

import java.util.*;
import java.util.stream.Collectors;

/** A place that has been reported, so it isn't reported again. One text line on disk; later lines add to earlier ones. */
record ReportedPlace(int chunkX, int chunkZ, Set<Long> chunks) {
    String toLine() {
        return chunkX + " " + chunkZ + " "
                + chunks.stream().map(k -> Chunks.x(k) + "," + Chunks.z(k)).collect(Collectors.joining(";"));
    }

    static List<ReportedPlace> parse(List<String> lines) {
        Map<Long, ReportedPlace> places = new LinkedHashMap<>();
        for (String line : lines) {
            try {
                String[] parts = line.trim().split(" ");
                int x = Integer.parseInt(parts[0]), z = Integer.parseInt(parts[1]);
                Set<Long> chunks = new HashSet<>();
                for (String chunk : parts[2].split(";")) {
                    String[] xz = chunk.split(",");
                    chunks.add(Chunks.key(Integer.parseInt(xz[0]), Integer.parseInt(xz[1])));
                }
                places.computeIfAbsent(Chunks.key(x, z), k -> new ReportedPlace(x, z, new HashSet<>())).chunks.addAll(chunks);
            } catch (RuntimeException e) {
                // A line cut short by a crash; at worst that place is reported once more.
            }
        }
        return new ArrayList<>(places.values());
    }
}
