package com.minischeduler.schedule;

import java.time.LocalDateTime;

/**
 * 每日定点调度：每天在 hour:minute:second 执行。
 * 若 base 当天的时间点已过（或刚好相等），则返回明天的同一时间。
 */
public class DailySchedule implements Schedule {

    private final int hour;
    private final int minute;
    private final int second;

    public DailySchedule(int hour, int minute) {
        this(hour, minute, 0);
    }

    public DailySchedule(int hour, int minute, int second) {
        if (hour < 0 || hour > 23) {
            throw new IllegalArgumentException("小时必须在 0~23: " + hour);
        }
        if (minute < 0 || minute > 59) {
            throw new IllegalArgumentException("分钟必须在 0~59: " + minute);
        }
        if (second < 0 || second > 59) {
            throw new IllegalArgumentException("秒必须在 0~59: " + second);
        }
        this.hour = hour;
        this.minute = minute;
        this.second = second;
    }

    public int getHour() {
        return hour;
    }

    public int getMinute() {
        return minute;
    }

    public int getSecond() {
        return second;
    }

    @Override
    public LocalDateTime nextAfter(LocalDateTime base) {
        LocalDateTime today = base.toLocalDate().atTime(hour, minute, second);
        if (today.isAfter(base)) {
            return today;
        }
        return today.plusDays(1);
    }
}
