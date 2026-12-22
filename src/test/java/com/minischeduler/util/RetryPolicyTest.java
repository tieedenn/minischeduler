package com.minischeduler.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/**
 * UT03：RetryPolicy 单元测试（不连数据库）。
 */
public class RetryPolicyTest {

    @Test
    public void test_fixedPolicy_alwaysReturnsBase() {
        RetryPolicy policy = new FixedRetryPolicy(5);
        for (int n = 1; n <= 5; n++) {
            assertEquals(5, policy.delaySeconds(n));
        }
    }

    @Test
    public void test_exponentialPolicy_base5_capsAt60() {
        RetryPolicy policy = new ExponentialBackoffPolicy(5);

        assertEquals(5, policy.delaySeconds(1));
        assertEquals(10, policy.delaySeconds(2));
        assertEquals(20, policy.delaySeconds(3));
        assertEquals(40, policy.delaySeconds(4));
        assertEquals(60, policy.delaySeconds(5));
        assertEquals(60, policy.delaySeconds(6));
    }

    @Test
    public void test_exponentialPolicy_largeAttempt_noOverflow() {
        RetryPolicy policy = new ExponentialBackoffPolicy(5);
        assertEquals(60, policy.delaySeconds(100));
        assertEquals(60, policy.delaySeconds(Integer.MAX_VALUE));
    }

    @Test
    public void test_constructor_nonPositiveBase_throws() {
        assertThrows(IllegalArgumentException.class, () -> new FixedRetryPolicy(0));
        assertThrows(IllegalArgumentException.class, () -> new ExponentialBackoffPolicy(-1));
    }
}
