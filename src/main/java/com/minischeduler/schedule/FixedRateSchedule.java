package com.minischeduler.schedule;

import java.time.LocalDateTime;

/**
 * 固定间隔调度：下一次执行时间 = base + intervalSec 秒。
 */
public class FixedRateSchedule implements Schedule {

    private final int intervalSec;

    public FixedRateSchedule(int intervalSec) {
        if (intervalSec <= 0) {
            throw new IllegalArgumentException("间隔秒数必须大于 0: " + intervalSec);
        }
        this.intervalSec = intervalSec;
    }

    public int getIntervalSec() {
        return intervalSec;
    }

    @Override
    public LocalDateTime nextAfter(LocalDateTime base) {
        return base.plusSeconds(intervalSec);
    }
}
