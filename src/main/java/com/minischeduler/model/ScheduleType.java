package com.minischeduler.model;

/** 调度方式：一次性 / 固定间隔 / 每日定点 / 5 段 cron。 */
public enum ScheduleType {
    ONCE,
    FIXED_RATE,
    DAILY,
    CRON
}
