package dev.chxis.zenithpilot.web;

import com.sun.net.httpserver.HttpExchange;
import dev.chxis.zenithpilot.xaero.SurfaceLog;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * What Map Link on the owner's computer may ask for: GET /xaero/new?since=..., with the token as "Authorization: Bearer ...".
 * The answer is pieces as {@code Pack} describes them, and the header X-Next says what to ask for next time. It is empty
 * when there is nothing new. The token opens nothing else, and the website's login doesn't open this.
 */
public final class MapLinkDoor {
    static final String PATH = "/xaero/new", TOKEN_FILE = "map-link-token.txt";
    private static final int MOST = 2 << 20;

    private final SurfaceLog log;
    private final byte[] token;

    /** Makes the token the first time. */
    public MapLinkDoor(Path folder, SurfaceLog log) throws IOException {
        this.log = log;
        Path file = folder.resolve(TOKEN_FILE);
        if (!Files.exists(file) || Files.size(file) == 0) WebSettings.secret(file, HexFormat.of().formatHex(Passwords.randomBytes(32)));
        String text = Files.readString(file).trim();
        if (text.length() < 32) throw new IOException(TOKEN_FILE + " is too short. Delete it to get a new one");
        token = text.getBytes(StandardCharsets.UTF_8);
    }

    boolean opens(HttpExchange exchange) {
        String sent = exchange.getRequestHeaders().getFirst("Authorization");
        return sent != null && sent.startsWith("Bearer ") && MessageDigest.isEqual(sent.substring(7).getBytes(StandardCharsets.UTF_8), token);
    }

    void answer(HttpExchange exchange, String since) throws IOException {
        SurfaceLog.Part part = log.since(since, MOST);
        var headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "application/octet-stream");
        headers.set("X-Next", part.next());
        if (part.length() == 0) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }
        // Piece by piece, so it never fills the memory.
        try (FileChannel in = FileChannel.open(part.file())) {
            exchange.sendResponseHeaders(200, part.length());
            ByteBuffer some = ByteBuffer.allocate(1 << 16);
            for (long at = part.from(), end = at + part.length(); at < end; at += some.position()) {
                some.clear().limit((int) Math.min(some.capacity(), end - at));
                if (in.read(some, at) <= 0) throw new IOException("the file got shorter");
                exchange.getResponseBody().write(some.array(), 0, some.position());
            }
        }
    }
}
