package com.minischeduler.model;

/** 本次执行的触发来源，写入 t_task_run.trigger_source。 */
public enum TriggerSource {
    /** 调度线程扫描到 next_run_time 到期后触发。 */
    SCHEDULE,
    /** 用户在控制台手动立即执行。 */
    MANUAL,
    /** 前置任务执行成功后按依赖关系触发。 */
    DEPENDENCY
}
