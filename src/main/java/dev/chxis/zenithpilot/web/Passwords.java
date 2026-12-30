package dev.chxis.zenithpilot.web;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/** Makes and checks passwords. Only a slow, salted hash is ever kept. */
final class Passwords {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int ROUNDS = 310_000, SALT = 16, HASH = 32;
    /** Without letters that look like each other. */
    private static final String LETTERS = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private Passwords() { }

    static String random() {
        StringBuilder password = new StringBuilder();
        for (int i = 0; i < 24; i++) password.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
        return password.toString();
    }

    static byte[] randomBytes(int count) {
        byte[] bytes = new byte[count];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    static String hash(String password) {
        byte[] salt = randomBytes(SALT);
        var text = Base64.getEncoder();
        return "pbkdf2$" + ROUNDS + "$" + text.encodeToString(salt) + "$" + text.encodeToString(hash(password, salt, ROUNDS));
    }

    static boolean matches(String password, String hash) {
        String[] parts = hash.split("\\$");
        if (parts.length != 4 || !parts[0].equals("pbkdf2")) return false;
        try {
            var bytes = Base64.getDecoder();
            return MessageDigest.isEqual(hash(password, bytes.decode(parts[2]), Integer.parseInt(parts[1])), bytes.decode(parts[3]));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] hash(String password, byte[] salt, int rounds) {
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(new PBEKeySpec(password.toCharArray(), salt, rounds, HASH * 8)).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Every Java has this", e);
        }
    }
}
