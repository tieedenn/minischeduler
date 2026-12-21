package com.minischeduler.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

/**
 * 密码工具：16 字节随机盐 + SHA-256(saltHex + 明文)，校验使用常量时间比较。
 *
 * <p>数据库只保存 salt（32 位十六进制）与 password_hash（64 位十六进制），不保存明文。
 */
public final class PasswordUtil {

    private static final int SALT_BYTES = 16;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordUtil() {
    }

    /** 生成 16 字节随机盐，返回 32 位小写十六进制字符串。 */
    public static String generateSalt() {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        return toHex(salt);
    }

    /** 计算 SHA-256(saltHex + rawPassword) 的 64 位小写十六进制结果。 */
    public static String hash(String rawPassword, String saltHex) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] data = (saltHex + rawPassword).getBytes(StandardCharsets.UTF_8);
            return toHex(digest.digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前 JDK 不支持 SHA-256", e);
        }
    }

    /** 校验明文密码是否与库中的盐、哈希匹配。 */
    public static boolean verify(String rawPassword, String saltHex, String expectedHash) {
        if (rawPassword == null || saltHex == null || expectedHash == null) {
            return false;
        }
        byte[] actual = hash(rawPassword, saltHex).getBytes(StandardCharsets.UTF_8);
        byte[] expected = expectedHash.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(actual, expected);
    }

    /** 字节数组转小写十六进制字符串，每个字节固定输出两位（不足两位左侧补 0）。 */
    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
