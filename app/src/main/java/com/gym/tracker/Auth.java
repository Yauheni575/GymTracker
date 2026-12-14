package com.gym.tracker;

import android.content.Context;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class Auth {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String WRONG = "Неверный логин или пароль";

    private Auth() {
    }

    static String user(Context context) {
        return Db.get(context).login();
    }

    static final int ROUNDS = 600_000;

    static String passwordError(String password) {
        return validatePassword(password, 8);
    }

    static String backupPasswordError(String password) {
        return validatePassword(password, 15);
    }

    private static String validatePassword(String password, int minimum) {
        if (password.codePointCount(0, password.length()) < minimum || password.trim().isEmpty())
            return "Введите не менее " + minimum + " символов";
        if (password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
            return "Максимум 72 байта. Сократите парольную фразу";
        return null;
    }

    static String register(Context context, String login, String password) {
        if (!login.matches("[a-z0-9._-]{3,20}")) return "Логин: 3–20 латинских букв, цифр или символов . _ -";
        String error = passwordError(password);
        if (error != null) return error;
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        Db db = Db.get(context);
        long id = db.createUser(login, encode(salt), "v2:" + encode(hash(password, salt, ROUNDS)));
        if (id == -1) return "Такой логин уже занят";
        db.startSession(id);
        return null;
    }

    static String login(Context context, String login, String password) {
        Db db = Db.get(context);
        String[] stored = db.credentials(login);
        if (!matches(stored, password)) return WRONG;
        if (!stored[2].startsWith("v2:")) {
            byte[] salt = Base64.getDecoder().decode(stored[1]);
            String upgraded = "v2:" + encode(hash(password, salt, ROUNDS));
            db.getWritableDatabase().execSQL("UPDATE users SET hash=? WHERE id=? AND hash=?",
                    new Object[]{upgraded, stored[0], stored[2]});
        }
        db.startSession(Long.parseLong(stored[0]));
        return null;
    }

    static void logout(Context context) {
        Db.get(context).endSession();
    }

    static boolean matches(String[] stored, String password) {
        if (stored == null) return false;
        Base64.Decoder decoder = Base64.getDecoder();
        boolean current = stored[2].startsWith("v2:");
        byte[] expected = decoder.decode(current ? stored[2].substring(3) : stored[2]);
        return MessageDigest.isEqual(expected, hash(password, decoder.decode(stored[1]), current ? ROUNDS : 50_000));
    }

    static byte[] hash(String password, byte[] salt, int rounds) {
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(new PBEKeySpec(password.toCharArray(), salt, rounds, 256))
                    .getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String encode(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }
}
