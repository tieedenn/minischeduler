package com.minischeduler.model;

/** 调度方式：一次性 / 固定间隔 / 每日定点 / 5 段 cron。 */
public enum ScheduleType {
    /** 一次性执行：scheduleExpr 为 "yyyy-MM-dd HH:mm:ss"。 */
    ONCE,
    /** 固定间隔：scheduleExpr 为间隔秒数，以上次触发时刻为基准计算下一次。 */
    FIXED_RATE,
    /** 每日定点：scheduleExpr 为 "HH:mm" 或 "HH:mm:ss"。 */
    DAILY,
    /** 5 段 cron：scheduleExpr 为 "分 时 日 月 周"。 */
    CRON
}
