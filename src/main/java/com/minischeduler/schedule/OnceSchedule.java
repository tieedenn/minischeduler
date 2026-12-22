package com.minischeduler.schedule;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 一次性调度：只在 runAt 执行一次。
 */
public class OnceSchedule implements Schedule {

    private final LocalDateTime runAt;

    public OnceSchedule(LocalDateTime runAt) {
        this.runAt = Objects.requireNonNull(runAt, "runAt");
    }

    public LocalDateTime getRunAt() {
        return runAt;
    }

    /** runAt 严格晚于 base 时返回 runAt，否则返回 null（已过期或刚好相等都不再执行）。 */
    @Override
    public LocalDateTime nextAfter(LocalDateTime base) {
        if (base == null) {
            return runAt;
        }
        return runAt.isAfter(base) ? runAt : null;
    }
}
