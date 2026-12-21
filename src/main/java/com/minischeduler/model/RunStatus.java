package com.minischeduler.model;

/** 执行记录状态，终态为除 RUNNING 以外的五种。 */
public enum RunStatus {
    /** 执行中（记录已插入，尚未结束）。 */
    RUNNING,
    /** 执行成功。 */
    SUCCESS,
    /** 执行失败（命令返回非 0、HTTP 非 2xx、FAIL 内置任务等）。 */
    FAILED,
    /** 执行超时，已被强制中断。 */
    TIMEOUT,
    /** 提交线程池时被拒绝（队列已满且无法扩容）。 */
    REJECTED,
    /** 未真正执行即跳过，原因见 skipReason（同一任务正在执行）。 */
    SKIPPED
}
