package dev.chxis.zenithpilot.xaero;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.InflaterInputStream;

/** Reads what Pack writes, the way it is described there. */
final class Unpack {
    record Layer(String state, int opacity, int light) { }

    static final class Chunk {
        String dimension;
        int x, z, age;
        long time;
        /** Null when only the age came. */
        String[] state, biome;
        final int[] height = new int[256], top = new int[256], light = new int[256];
        final List<List<Layer>> over = new ArrayList<>();
    }

    static List<Chunk> all(byte[] bytes) throws IOException {
        List<Chunk> all = new ArrayList<>();
        var in = new DataInputStream(new ByteArrayInputStream(bytes));
        while (in.available() > 0) {
            if (in.readInt() != Pack.MAGIC) throw new IOException("not a piece");
            byte[] piece = new byte[in.readInt()];
            int sum = in.readInt();
            in.readFully(piece);
            CRC32 is = new CRC32();
            is.update(piece);
            if ((int) is.getValue() != sum) throw new IOException("damaged");
            piece(piece, all);
        }
        return all;
    }

    private static void piece(byte[] piece, List<Chunk> to) throws IOException {
        var head = new DataInputStream(new ByteArrayInputStream(piece));
        if (head.readByte() != Pack.VERSION) throw new IOException("other version");
        String dimension = head.readUTF();
        int rx = head.readInt(), rz = head.readInt();
        var in = new DataInputStream(new InflaterInputStream(head));
        in.readInt();
        int n = number(in);
        String[] states = names(in), biomes = names(in);
        List<Chunk> pixels = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Chunk c = new Chunk();
            int place = in.readShort(), age = in.readUnsignedByte();
            c.dimension = dimension;
            c.x = rx * 32 + (place >> 5);
            c.z = rz * 32 + (place & 31);
            c.age = age & 127;
            c.time = in.readLong();
            to.add(c);
            if (age < 128) continue;
            c.state = new String[256];
            c.biome = new String[256];
            pixels.add(c);
        }
        for (Chunk c : pixels) for (int i = 0; i < 256; i++) c.state[i] = states[number(in)];
        for (Chunk c : pixels) for (int i = 0; i < 256; i++) c.height[i] = signed(in) + (i == 0 ? 0 : c.height[i < 16 ? i - 1 : i - 16]);
        for (Chunk c : pixels) for (int i = 0; i < 256; i++) c.top[i] = signed(in) + c.height[i];
        for (Chunk c : pixels) for (int i = 0; i < 256; i++) c.light[i] = in.readByte();
        for (Chunk c : pixels) for (int i = 0; i < 256; i++) c.biome[i] = biomes[number(in)];
        List<int[]> layers = new ArrayList<>();
        List<List<Layer>> columns = new ArrayList<>();
        for (Chunk c : pixels) for (int i = 0; i < 256; i++) {
            List<Layer> column = new ArrayList<>();
            c.over.add(column);
            for (int j = in.readByte(); j > 0; j--) columns.add(column);
        }
        for (int i = 0; i < columns.size(); i++) layers.add(new int[]{number(in)});
        for (int i = 0; i < columns.size(); i++) {
            int b = in.readUnsignedByte();
            columns.get(i).add(new Layer(states[layers.get(i)[0]], b & 15, b >> 4));
        }
        if (in.read() != -1) throw new IOException("more than expected");
    }

    private static String[] names(DataInputStream in) throws IOException {
        String[] names = new String[number(in)];
        for (int i = 0; i < names.length; i++) names[i] = in.readUTF();
        return names;
    }

    private static int signed(DataInputStream in) throws IOException {
        int n = number(in);
        return n >>> 1 ^ -(n & 1);
    }

    private static int number(DataInputStream in) throws IOException {
        int n = 0;
        for (int shift = 0; ; shift += 7) {
            int b = in.readUnsignedByte();
            n |= (b & 127) << shift;
            if (b < 128) return n;
        }
    }
}
