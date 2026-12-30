package dev.chxis.zenithpilot.world;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/** Writes PNG pictures. */
final class Png {
    private Png() { }

    /** One byte per point, which picks a colour with its transparency on top. */
    static byte[] indexed(byte[] points, int side, int[] argb) {
        byte[] colors = new byte[argb.length * 3], alphas = new byte[argb.length];
        for (int i = 0; i < argb.length; i++) {
            colors[i * 3] = (byte) (argb[i] >> 16);
            colors[i * 3 + 1] = (byte) (argb[i] >> 8);
            colors[i * 3 + 2] = (byte) argb[i];
            alphas[i] = (byte) (argb[i] >>> 24);
        }
        byte[] rows = new byte[side * (side + 1)];
        for (int y = 0; y < side; y++) System.arraycopy(points, y * side, rows, y * (side + 1) + 1, side);
        return write(side, 3, rows, colors, alphas);
    }

    static byte[] full(int[] rgb, int side) {
        byte[] rows = new byte[side * (side * 3 + 1)];
        int to = 0;
        for (int i = 0; i < rgb.length; i++) {
            if (i % side == 0) to++;
            rows[to++] = (byte) (rgb[i] >> 16);
            rows[to++] = (byte) (rgb[i] >> 8);
            rows[to++] = (byte) rgb[i];
        }
        return write(side, 2, rows, null, null);
    }

    private static byte[] write(int side, int kind, byte[] rows, byte[] colors, byte[] alphas) {
        try {
            var bytes = new ByteArrayOutputStream();
            var out = new DataOutputStream(bytes);
            out.write(new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'});
            var head = new ByteArrayOutputStream();
            var h = new DataOutputStream(head);
            h.writeInt(side);
            h.writeInt(side);
            h.write(new byte[]{8, (byte) kind, 0, 0, 0});
            part(out, "IHDR", head.toByteArray());
            if (colors != null) {
                part(out, "PLTE", colors);
                part(out, "tRNS", alphas);
            }
            var packed = new ByteArrayOutputStream();
            var deflater = new Deflater(4);
            try (var to = new DeflaterOutputStream(packed, deflater)) {
                to.write(rows);
            } finally {
                deflater.end();
            }
            part(out, "IDAT", packed.toByteArray());
            part(out, "IEND", new byte[0]);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e); // never happens in memory
        }
    }

    private static void part(DataOutputStream out, String name, byte[] bytes) throws IOException {
        byte[] type = name.getBytes(StandardCharsets.US_ASCII);
        CRC32 sum = new CRC32();
        sum.update(type);
        sum.update(bytes);
        out.writeInt(bytes.length);
        out.write(type);
        out.write(bytes);
        out.writeInt((int) sum.getValue());
    }
}
