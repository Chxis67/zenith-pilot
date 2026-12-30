package dev.chxis.zenithpilot.web;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginsTest {
    private static final String HASH = Passwords.hash("right password");
    private final AtomicLong now = new AtomicLong(1_000_000);
    private final Logins logins = new Logins(HASH, now::get);

    @Test void hashesAreSaltedAndChecked() {
        assertNotEquals(HASH, Passwords.hash("right password"));
        assertFalse(HASH.contains("right"));
        assertTrue(Passwords.matches("right password", HASH));
        assertFalse(Passwords.matches("wrong password", HASH));
        assertFalse(Passwords.matches("", HASH));
        assertFalse(Passwords.matches("anything", "broken"));
        assertFalse(Passwords.matches("anything", ""));
        assertEquals(24, Passwords.random().length());
    }

    @Test void tooManyTriesHaveToWait() {
        for (int i = 0; i < Logins.TRIES; i++) assertEquals(Logins.Result.WRONG, logins.check("guess", "a"));
        assertEquals(Logins.Result.WAIT, logins.check("right password", "a"));
        assertEquals(Logins.Result.OK, logins.check("right password", "b"));
        now.addAndGet(Logins.WAIT + 1);
        assertEquals(Logins.Result.OK, logins.check("right password", "a"));
    }

    @Test void manyAddressesAreStoppedToo() {
        for (int i = 0; i < Logins.ALL_TRIES; i++) assertEquals(Logins.Result.WRONG, logins.check("guess", "address " + i));
        assertEquals(Logins.Result.WAIT, logins.check("guess", "another"));
    }

    @Test void sessionsEnd() {
        String cookie = logins.open(), other = logins.open();
        assertNotEquals(cookie, other);
        assertTrue(logins.isOpen(cookie));
        assertFalse(logins.isOpen(cookie + "x"));
        assertFalse(logins.isOpen(null));
        logins.close(cookie);
        assertFalse(logins.isOpen(cookie));
        now.addAndGet(Logins.LASTS + 1);
        assertFalse(logins.isOpen(other));
    }
}
