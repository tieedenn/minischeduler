package com.minischeduler.model;

/** 执行记录状态，终态为除 RUNNING 以外的五种。 */
public enum RunStatus {
    RUNNING,
    SUCCESS,
    FAILED,
    TIMEOUT,
    REJECTED,
    SKIPPED
}
