package com.minischeduler.util;

/**
 * 重试策略接口（策略模式）：决定第 failedAttemptNo 次尝试失败后，到下一次尝试前等待多少秒。
 */
public interface RetryPolicy {

    /**
     * 计算重试等待秒数。
     *
     * @param failedAttemptNo 刚失败的尝试序号（从 1 开始，首次执行失败传 1）
     * @return 等待秒数
     */
    int delaySeconds(int failedAttemptNo);
}
