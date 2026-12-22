package com.minischeduler.util;

/**
 * 固定间隔重试：每次失败后都等待 baseSeconds 秒。
 */
public class FixedRetryPolicy implements RetryPolicy {

    private final int baseSeconds;

    public FixedRetryPolicy(int baseSeconds) {
        if (baseSeconds < 1) {
            throw new IllegalArgumentException("重试间隔必须大于 0: " + baseSeconds);
        }
        this.baseSeconds = baseSeconds;
    }

    public int getBaseSeconds() {
        return baseSeconds;
    }

    @Override
    public int delaySeconds(int failedAttemptNo) {
        return baseSeconds;
    }
}
