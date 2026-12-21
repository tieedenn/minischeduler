package com.minischeduler.model;

/** 执行排队优先级；只影响线程池排队顺序，不影响调度时间。 */
public enum Priority {
    /** 高优先级，使用独立线程池，避免被低优先级任务拖慢。 */
    HIGH,
    /** 默认优先级。 */
    NORMAL,
    /** 低优先级。 */
    LOW
}
