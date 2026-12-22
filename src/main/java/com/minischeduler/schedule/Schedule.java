package com.minischeduler.schedule;

import java.time.LocalDateTime;

/**
 * 调度策略接口（策略模式）：根据基准时间计算下一次执行时间。
 */
public interface Schedule {

    /**
     * 返回严格晚于 base 的下一次执行时间；没有下一次返回 null。
     *
     * @param base 基准时间
     * @return 下一次执行时间或 null
     */
    LocalDateTime nextAfter(LocalDateTime base);
}
