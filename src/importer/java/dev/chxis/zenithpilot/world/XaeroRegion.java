package dev.chxis.zenithpilot.world;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import java.util.zip.ZipInputStream;

/** Reads the region files of Xaero's World Map (save versions 6.7 to 7.8), and draws their chunks like {@link TopDown} does. */
final class XaeroRegion {
    /** Water plants that reach further down than the map tells. */
    private static final String KELP = "kelp";

    interface Reader { void chunk(int x, int z, byte[] colors); }

    /** What a column shows from above. */
    private static final class Column {
        int color, y, depth;
        boolean kelp;
    }

    private record State(int color, boolean kelp) { }

    private final ToIntFunction<String> colorOf;
    private final List<State> states = new ArrayList<>();
    private final Column[] columns = new Column[256];
    private DataInputStream in;
    private int major, minor, biomes;

    /** @param colorOf the map colour of a block by its name without "minecraft:" */
    XaeroRegion(ToIntFunction<String> colorOf) {
        this.colorOf = colorOf;
        for (int i = 0; i < 256; i++) columns[i] = new Column();
    }

    /** Chunks are given by their place in the region, 0 to 31. */
    void read(byte[] zip, Reader to) throws IOException {
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
            if (z.getNextEntry() == null) throw new EOFException("empty zip");
            in = new DataInputStream(new ByteArrayInputStream(z.readAllBytes()));
        }
        states.clear();
        biomes = 0;
        if (in.read() != 255) throw new IOException("a very old save version");
        int version = in.readInt();
        major = version >> 16 & 65535;
        minor = version & 65535;
        if (major < 6 || major > 7 || minor < 7 || minor > 8) throw new IOException("save version " + major + "." + minor);
        int at;
        while ((at = in.read()) != -1) {
            int gx = at >> 4, gz = at & 15;
            if (gx > 7 || gz > 7) throw new IOException("damaged region file");
            for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) {
                int first = in.readInt();
                if (first == -1) continue;
                for (int c = 0; c < 256; c++) column(columns[c], c == 0 ? first : in.readInt());
                in.skipNBytes(6);
                to.chunk(gx * 4 + i, gz * 4 + j, draw());
            }
        }
    }

    private void column(Column c, int bits) throws IOException {
        State ground = (bits & 1) == 0 ? new State(colorOf.applyAsInt("grass_block"), false) : state((bits & 1 << 21) != 0);
        int height = (bits & 64) != 0 ? in.read() : (bits >> 12 & 255 | (bits >> 25 & 15) << 8) << 20 >> 20;
        // Only the lowest byte of the top is saved.
        int above = (bits & 1 << 24) != 0 ? in.read() - height & 255 : 0;
        c.color = ground.color;
        c.kelp = ground.kelp;
        c.y = height;
        c.depth = 0;
        boolean covered = false;
        if ((bits & 2) != 0) for (int i = 0, n = in.read(); i < n; i++) {
            int over = in.readInt();
            State state = (over & 1) == 0 ? new State(MapColors.WATER, false) : state((over & 1 << 10) != 0);
            if ((over & 4) != 0) in.readInt();
            int opacity = minor >= 8 ? over >> 11 & 15 : (over & 8) != 0 ? in.readInt() : 1;
            if (covered || state.color == 0) continue;
            covered = true;
            // A block that stands in the topmost water covers it.
            if (state.color == MapColors.WATER && above == 0 && ground.color != 0 && ground.color != MapColors.WATER) continue;
            c.color = state.color;
            c.y = height + Math.max(0, above - i);
            if (c.color == MapColors.WATER) c.depth = minor >= 8 ? opacity : Math.max(opacity, above);
        }
        if ((bits & 1 << 20) != 0) {
            if ((bits & 1 << 22) == 0) {
                if (in.readInt() >= biomes) throw new IOException("damaged region file");
            } else {
                if ((bits & 1 << 23) != 0) throw new IOException("biomes by number");
                in.readUTF();
                biomes++;
            }
        }
    }

    private byte[] draw() {
        int deepest = 0;
        for (Column c : columns) deepest = Math.max(deepest, c.depth);
        byte[] colors = new byte[TopDown.SIDE * TopDown.SIDE];
        for (int pz = 0; pz < TopDown.SIDE; pz++) for (int px = 0; px < TopDown.SIDE; px++) {
            // The same columns as in TopDown.
            Column c = columns[px * 2 + 1 << 4 | pz * 2 + 1], north = columns[px * 2 + 1 << 4 | pz * 2];
            if (c.color == 0) continue;
            int shade;
            if (c.color == MapColors.WATER) {
                int depth = c.kelp ? deepest : c.depth;
                shade = depth < 4 ? MapColors.HIGH : depth < 9 ? MapColors.NORMAL : MapColors.LOW;
            } else shade = north.color == 0 || c.y == north.y ? MapColors.NORMAL : c.y > north.y ? MapColors.HIGH : MapColors.LOW;
            colors[pz * TopDown.SIDE + px] = (byte) (c.color << 2 | shade);
        }
        return colors;
    }

    private State state(boolean fresh) throws IOException {
        if (!fresh) {
            int number = in.readInt();
            if (number < 0 || number >= states.size()) throw new IOException("damaged region file");
            return states.get(number);
        }
        if (in.read() != 10) throw new IOException("damaged region file");
        in.readUTF();
        String name = compound();
        name = name.substring(name.indexOf(':') + 1);
        if (major < 7 && name.equals("grass_path")) name = "dirt_path";
        State state = new State(colorOf.applyAsInt(name), name.startsWith(KELP));
        states.add(state);
        return state;
    }

    /** Skips an NBT compound. @return the text called Name in it */
    private String compound() throws IOException {
        String name = "";
        int kind;
        while ((kind = in.readUnsignedByte()) != 0) {
            String key = in.readUTF();
            switch (kind) {
                case 1 -> in.readByte();
                case 2 -> in.readShort();
                case 3 -> in.readInt();
                case 4 -> in.readLong();
                case 8 -> {
                    String text = in.readUTF();
                    if (key.equals("Name")) name = text;
                }
                case 10 -> compound();
                default -> throw new IOException("damaged region file");
            }
        }
        return name;
    }
}
