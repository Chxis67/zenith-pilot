package dev.chxis.zenithpilot.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Who is logged in, and how often someone has tried. */
final class Logins {
    static final int TRIES = 5, ALL_TRIES = 40;
    static final long WAIT = 15 * 60_000L, LASTS = 30L * 24 * 3600_000, LOOKS = 5000;
    private static final int MOST = 20, MOST_ADDRESSES = 1000;

    enum Result { OK, WRONG, WAIT }

    private record Tries(int count, long since) { }

    private final Supplier<String> passwordHash;
    private String lastHash;
    /** When it last looked whether the password is another one. */
    private long looked;
    private final LongSupplier clock;
    /** Hashes of the cookies, so that looking one up tells nothing about it. */
    private final Map<String, Long> sessions = new LinkedHashMap<>();
    private final Map<String, Tries> tries = new LinkedHashMap<>();
    private Tries all = new Tries(0, 0);

    /** @param passwordHash asked at every login, since the owner can choose a new password meanwhile */
    Logins(Supplier<String> passwordHash, LongSupplier clock) {
        this.passwordHash = passwordHash;
        lastHash = passwordHash.get();
        this.clock = clock;
    }

    Result check(String password, String address) {
        synchronized (this) {
            long now = clock.getAsLong();
            Tries here = tries.remove(address);
            if (here == null || now - here.since() > WAIT) here = new Tries(0, now);
            if (now - all.since() > WAIT) all = new Tries(0, now);
            boolean wait = here.count() >= TRIES || all.count() >= ALL_TRIES;
            // Counted before looking, so many tries at the same time don't get past.
            if (!wait) {
                here = new Tries(here.count() + 1, here.since());
                all = new Tries(all.count() + 1, all.since());
            }
            tries.put(address, here);
            if (tries.size() > MOST_ADDRESSES) tries.remove(tries.keySet().iterator().next());
            if (wait) return Result.WAIT;
        }
        String hash = passwordHash.get();
        if (!Passwords.matches(password, hash)) return Result.WRONG;
        synchronized (this) {
            changed(hash);
            Tries here = tries.remove(address);
            if (here != null) all = new Tries(Math.max(0, all.count() - here.count()), all.since());
        }
        return Result.OK;
    }

    synchronized String open() {
        String cookie = Base64.getUrlEncoder().withoutPadding().encodeToString(Passwords.randomBytes(32));
        sessions.put(hash(cookie), clock.getAsLong() + LASTS);
        if (sessions.size() > MOST) sessions.remove(sessions.keySet().iterator().next());
        return cookie;
    }

    synchronized boolean isOpen(String cookie) {
        if (cookie == null || cookie.length() > 100) return false;
        String key = hash(cookie);
        // The password is in a file, which isn't read again for every picture of the map.
        if (sessions.containsKey(key) && Math.abs(clock.getAsLong() - looked) >= LOOKS) {
            looked = clock.getAsLong();
            changed(passwordHash.get());
        }
        Long until = sessions.get(key);
        if (until == null) return false;
        if (until > clock.getAsLong()) return true;
        sessions.remove(key);
        return false;
    }

    /** Whoever logged in with the old password has to do it again. */
    private void changed(String hash) {
        if (!hash.equals(lastHash)) sessions.clear();
        lastHash = hash;
    }

    synchronized void close(String cookie) {
        if (cookie != null) sessions.remove(hash(cookie));
    }

    private static String hash(String cookie) {
        try {
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(cookie.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java has this", e);
        }
    }
}
