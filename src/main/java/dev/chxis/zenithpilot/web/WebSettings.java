package dev.chxis.zenithpilot.web;

import dev.chxis.stashfinder.core.AtomicFile;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;

/**
 * What the owner can set, in website.json.
 *
 * <p>The first start makes a random password. It's written once to {@link #PASSWORD_FILE} and only its hash is kept.
 * To choose another one, run scripts/website-password on the server, or write it as newPassword and start again.
 */
public final class WebSettings {
    static final String PASSWORD_FILE = "website-password.txt";
    static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int LEAST = 10, PORT = 8642;

    /** Another copy of ZenithProxy with its own website. */
    public record Account(String name, String address) { }

    final Path folder;
    /** 127.0.0.1 is only this machine. 0.0.0.0 is everyone who can reach it. */
    String address = "127.0.0.1";
    int port = PORT;
    /** Set when a proxy in front of the website speaks HTTPS, so the browser never sends the login without it. */
    boolean https;
    String passwordHash = "";
    List<Account> accounts = List.of();

    private WebSettings(Path folder) { this.folder = folder; }

    public static WebSettings load(Path folder) throws IOException {
        Files.createDirectories(folder);
        WebSettings settings = new WebSettings(folder);
        Path file = folder.resolve("website.json");
        String wanted = "";
        if (Files.exists(file)) {
            try {
                wanted = settings.read(JSON.readTree(Files.readString(file)));
            } catch (JacksonException | IllegalArgumentException e) {
                // Its text could hold the password, so only the place of the mistake is told.
                throw new IOException("website.json has a mistake in it" + (e instanceof JacksonException j && j.getLocation() != null
                    ? " on line " + j.getLocation().getLineNr() : e instanceof JacksonException ? "" : ": " + e.getMessage()));
            }
        }
        if (!wanted.isEmpty()) {
            settings.passwordHash = Passwords.hash(wanted);
            Files.deleteIfExists(folder.resolve(PASSWORD_FILE));
        } else if (settings.passwordHash.isEmpty()) {
            String password = Passwords.random();
            settings.tell(password);
            settings.passwordHash = Passwords.hash(password);
        }
        settings.write(file);
        return settings;
    }

    /** Reads the file again, because scripts/website-password changes it while this runs. */
    synchronized String passwordHash() {
        try {
            String now = JSON.readTree(Files.readString(folder.resolve("website.json"))).path("passwordHash").asString("");
            if (!now.isEmpty()) passwordHash = now;
        } catch (IOException | JacksonException e) {
            // The one we know still counts.
        }
        return passwordHash;
    }

    private String read(JsonNode all) {
        address = all.path("address").asString(address);
        port = all.path("port").asInt(port);
        https = all.path("https").asBoolean(https);
        passwordHash = all.path("passwordHash").asString("");
        if (port < 0 || port > 65535) throw new IllegalArgumentException("port must be between 0 and 65535");
        var others = new ArrayList<Account>();
        for (JsonNode one : all.path("accounts")) {
            String name = one.path("name").asString(""), at = one.path("address").asString("");
            if (name.isBlank() && at.isBlank()) continue;
            if (!at.matches("https?://[A-Za-z0-9.\\-\\[\\]:]+/?")) throw new IllegalArgumentException("an account's address must look like http://192.168.0.2:8643");
            others.add(new Account(name, at));
        }
        accounts = List.copyOf(others);
        String wanted = all.path("newPassword").asString("");
        if (!wanted.isEmpty() && wanted.length() < LEAST) throw new IllegalArgumentException("newPassword must have at least " + LEAST + " characters");
        return wanted;
    }

    private void write(Path file) throws IOException {
        ObjectNode all = JSON.createObjectNode();
        all.put("address", address).put("port", port).put("https", https).put("passwordHash", passwordHash).put("newPassword", "");
        var others = all.putArray("accounts");
        for (Account a : accounts) others.addObject().put("name", a.name()).put("address", a.address());
        AtomicFile.write(file, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(all) + "\n");
        onlyOwner(file);
    }

    private void tell(String password) throws IOException {
        secret(folder.resolve(PASSWORD_FILE), password);
    }

    static void secret(Path file, String text) throws IOException {
        Files.deleteIfExists(file);
        Files.createFile(file);
        onlyOwner(file);
        Files.write(file, (text + "\n").getBytes(StandardCharsets.UTF_8), StandardOpenOption.WRITE);
    }

    /** Once the owner has logged in, the readable password isn't needed any more. */
    boolean forgetPassword() {
        try {
            return Files.deleteIfExists(folder.resolve(PASSWORD_FILE));
        } catch (IOException e) {
            return false;
        }
    }

    private static void onlyOwner(Path file) throws IOException {
        if (file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        }
    }
}
