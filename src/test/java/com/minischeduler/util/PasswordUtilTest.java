package com.minischeduler.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * UT11：PasswordUtil 单元测试（不连数据库）。
 */
public class PasswordUtilTest {

    /** 与 sql/schema.sql 预置管理员 admin / admin123 的数据一致。 */
    private static final String PRESET_SALT = "a1b2c3d4e5f60718293a4b5c6d7e8f90";
    private static final String PRESET_HASH = "0212b518b03b50cc62a0dadc9e897f48190e21e0af3ba93665b4b0085885e265";

    @Test
    public void test_hash_sameSaltSamePassword_returnsSameHash() {
        String first = PasswordUtil.hash("admin123", PRESET_SALT);
        String second = PasswordUtil.hash("admin123", PRESET_SALT);

        assertEquals(first, second);
        assertEquals("SHA-256 十六进制结果固定 64 位", 64, first.length());
        assertEquals("结果应为小写十六进制", first.toLowerCase(), first);
        assertEquals("应与 schema.sql 中预置管理员哈希一致", PRESET_HASH, first);
    }

    @Test
    public void test_hash_differentSalt_returnsDifferentHash() {
        String saltA = PasswordUtil.generateSalt();
        String saltB = PasswordUtil.generateSalt();

        String hashA = PasswordUtil.hash("admin123", saltA);
        String hashB = PasswordUtil.hash("admin123", saltB);

        assertNotEquals("不同盐即使明文相同哈希也必须不同", hashA, hashB);
    }

    @Test
    public void test_hash_differentPassword_returnsDifferentHash() {
        assertNotEquals(
                PasswordUtil.hash("admin123", PRESET_SALT),
                PasswordUtil.hash("admin124", PRESET_SALT)
        );
    }

    @Test
    public void test_verify_correctPassword_returnsTrue() {
        assertTrue(PasswordUtil.verify("admin123", PRESET_SALT, PRESET_HASH));
    }

    @Test
    public void test_verify_wrongPassword_returnsFalse() {
        assertFalse(PasswordUtil.verify("wrong_password", PRESET_SALT, PRESET_HASH));
        assertFalse(PasswordUtil.verify("", PRESET_SALT, PRESET_HASH));
    }

    @Test
    public void test_verify_nullArgument_returnsFalse() {
        assertFalse(PasswordUtil.verify(null, PRESET_SALT, PRESET_HASH));
        assertFalse(PasswordUtil.verify("admin123", null, PRESET_HASH));
        assertFalse(PasswordUtil.verify("admin123", PRESET_SALT, null));
    }

    @Test
    public void test_generateSalt_returns32LowercaseHexAndIsRandom() {
        String salt1 = PasswordUtil.generateSalt();
        String salt2 = PasswordUtil.generateSalt();

        assertEquals("16 字节盐转十六进制为 32 位", 32, salt1.length());
        assertTrue("只包含 0-9 与 a-f", salt1.matches("[0-9a-f]{32}"));
        assertNotEquals("两次生成的盐应不同", salt1, salt2);
    }
}
