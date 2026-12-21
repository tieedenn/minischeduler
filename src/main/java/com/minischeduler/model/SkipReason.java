package com.minischeduler.model;

/** SKIPPED 时的原因：同一任务正在执行。 */
public enum SkipReason {
    /** 同一任务上一次执行尚未结束，本次触发被跳过（防止并发重入）。 */
    ALREADY_RUNNING
}
