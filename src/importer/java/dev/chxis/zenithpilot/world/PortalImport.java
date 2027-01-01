package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.world.PortalFile.Seen;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;

/** Adds the nether portals XaeroPlus knows to a file of ours. Only a copy of its database is opened. */
public final class PortalImport {
    static final String DATABASE = "XaeroPlusPortals.db";

    private PortalImport() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            System.out.println("Give the folder Multiplayer_... of Xaero's World Map and the portals.txt to add them to. Again with another folder adds those too");
            System.exit(1);
        }
        if (!Files.exists(Path.of(args[0]).resolve(DATABASE))) {
            System.out.println("There is no " + DATABASE + " in that folder");
            System.exit(1);
        }
        PortalFile now = add(Path.of(args[0]), Path.of(args[1]));
        for (String d : PortalFile.DIMENSIONS) System.out.println(d + ": " + now.standing(d) + " portals in the file");
    }

    /** @return all that are in the file then */
    static PortalFile add(Path source, Path into) throws IOException, SQLException {
        PortalFile all = PortalFile.read(into);
        if (!Files.exists(source.resolve(DATABASE))) return all;
        Path copy = Files.createTempDirectory("zenith-pilot-portals");
        try {
            ChunkTimes.copy(source, copy, DATABASE);
            all.add(read(copy.resolve(DATABASE)));
        } finally {
            try (var files = Files.list(copy)) { for (Path one : files.toList()) Files.delete(one); }
            Files.delete(copy);
        }
        SafeFile.write(into, all.text().getBytes(StandardCharsets.ISO_8859_1));
        return all;
    }

    /** It has a table for each dimension with the chunk and when its portal was found, in milliseconds. */
    private static PortalFile read(Path database) throws SQLException {
        PortalFile all = new PortalFile();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + database); var s = c.createStatement()) {
            for (String dimension : PortalFile.DIMENSIONS) {
                String table = "minecraft:" + dimension;
                try (var r = s.executeQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = '" + table + "'")) {
                    if (!r.next()) continue;
                }
                try (var r = s.executeQuery("SELECT x, z, foundTime FROM \"" + table + "\"")) {
                    while (r.next()) {
                        int x = r.getInt(1), z = r.getInt(2);
                        if (PortalFile.isInWorld(x, z)) all.all.get(dimension).put(PortalFile.at(x, z), new Seen(Math.max(0, r.getLong(3) / 1000), 0));
                    }
                }
            }
        }
        return all;
    }
}
