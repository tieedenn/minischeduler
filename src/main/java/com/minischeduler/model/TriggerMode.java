package com.minischeduler.model;

/** 触发方式：定时触发 / 由前置任务成功后触发。 */
public enum TriggerMode {
    /** 定时任务：按 scheduleType + scheduleExpr 计算 nextRunTime，由调度线程触发。 */
    SCHEDULE,
    /** 依赖任务：没有自己的时间表，nextRunTime 恒为 null，由前置任务成功触发。 */
    DEPENDENT
}
