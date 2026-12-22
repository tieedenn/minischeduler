package com.minischeduler.util;

/**
 * 指数退避重试：第 n 次尝试失败后等待 min(base * 2^(n-1), 60) 秒。
 *
 * <p>例如 base=5：5、10、20、40、60、60……（封顶 60 秒）。
 */
public class ExponentialBackoffPolicy implements RetryPolicy {

    /** 退避封顶秒数。 */
    public static final int MAX_DELAY_SECONDS = 60;

    private final int baseSeconds;

    public ExponentialBackoffPolicy(int baseSeconds) {
        if (baseSeconds < 1) {
            throw new IllegalArgumentException("重试基准间隔必须大于 0: " + baseSeconds);
        }
        this.baseSeconds = baseSeconds;
    }

    public int getBaseSeconds() {
        return baseSeconds;
    }

    @Override
    public int delaySeconds(int failedAttemptNo) {
        int exponent = Math.max(0, failedAttemptNo - 1);
        // 先按 long 计算并限制移位次数，避免大 n 时溢出
        long delay = (long) baseSeconds << Math.min(exponent, 30);
        if (delay > MAX_DELAY_SECONDS) {
            return MAX_DELAY_SECONDS;
        }
        return (int) delay;
    }
}
