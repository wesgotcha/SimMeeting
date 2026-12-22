package com.simmeeting.service;

import com.simmeeting.exception.ValidationException;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * 密码加盐哈希（PBKDF2-HMAC-SHA256）。User 中只保存盐和哈希，不保存明文。
 */
public final class PasswordHasher {
    private static final int ITERATIONS = 120_000;
    private static final int KEY_LENGTH_BITS = 256;
    private static final int SALT_BYTES = 16;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9_\\u4e00-\\u9fa5]{2,20}$");

    private PasswordHasher() {
    }

    public static String newSalt() {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }

    public static String hash(String password, String saltBase64) {
        try {
            byte[] salt = Base64.getDecoder().decode(saltBase64);
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS);
            SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] key = factory.generateSecret(spec).getEncoded();
            spec.clearPassword();
            return Base64.getEncoder().encodeToString(key);
        } catch (NoSuchAlgorithmException | InvalidKeySpecException | IllegalArgumentException e) {
            throw new IllegalStateException("当前 Java 运行环境不支持 PBKDF2WithHmacSHA256，请使用 JDK 17 或更高版本。", e);
        }
    }

    public static boolean verify(String password, String saltBase64, String expectedHash) {
        if (password == null || saltBase64 == null || expectedHash == null) {
            return false;
        }
        String actual = hash(password, saltBase64);
        return MessageDigest.isEqual(actual.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                expectedHash.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public static String validateUsername(String rawUsername) throws ValidationException {
        String username = rawUsername == null ? "" : rawUsername.trim();
        if (username.isEmpty()) {
            throw new ValidationException("用户名不能为空。请输入 2-20 位字母、数字、下划线或中文。");
        }
        if (!USERNAME_PATTERN.matcher(username).matches()) {
            throw new ValidationException("用户名格式不正确：需为 2-20 位字母、数字、下划线或中文。请修改后重试。");
        }
        return username;
    }

    public static void validatePassword(String password) throws ValidationException {
        if (password == null || password.isEmpty()) {
            throw new ValidationException("密码不能为空。请设置至少 8 位且同时包含字母和数字的密码。");
        }
        if (password.length() < 8) {
            throw new ValidationException("密码长度不足 8 位。请设置至少 8 位且同时包含字母和数字的密码。");
        }
        if (password.length() > 64) {
            throw new ValidationException("密码过长（最多 64 位）。请缩短后重试。");
        }
        boolean hasLetter = password.chars().anyMatch(Character::isLetter);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        if (!hasLetter || !hasDigit) {
            throw new ValidationException("密码必须同时包含字母和数字。请修改后重试（例如 Java@2026）。");
        }
    }
}
