package com.minischeduler.model;

import java.time.LocalDateTime;

/**
 * 定时任务，对应 t_task 表。
 */
public class Task {

    private long id;
    private long userId;
    private String name;
    private TaskType taskType;
    private String params;
    private TriggerMode triggerMode;
    private ScheduleType scheduleType;
    private String scheduleExpr;
    private Priority priority;
    private int timeoutSec;
    private int retryLimit;
    private int retryIntervalSec;
    private boolean retryBackoff;
    private int alertAfterFails;
    private int alertSilenceSec;
    private boolean enabled;
    private LocalDateTime nextRunTime;
    private int consecutiveFails;
    private LocalDateTime lastAlertTime;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public long getUserId() {
        return userId;
    }

    public void setUserId(long userId) {
        this.userId = userId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public TaskType getTaskType() {
        return taskType;
    }

    public void setTaskType(TaskType taskType) {
        this.taskType = taskType;
    }

    public String getParams() {
        return params;
    }

    public void setParams(String params) {
        this.params = params;
    }

    public TriggerMode getTriggerMode() {
        return triggerMode;
    }

    public void setTriggerMode(TriggerMode triggerMode) {
        this.triggerMode = triggerMode;
    }

    public ScheduleType getScheduleType() {
        return scheduleType;
    }

    public void setScheduleType(ScheduleType scheduleType) {
        this.scheduleType = scheduleType;
    }

    public String getScheduleExpr() {
        return scheduleExpr;
    }

    public void setScheduleExpr(String scheduleExpr) {
        this.scheduleExpr = scheduleExpr;
    }

    public Priority getPriority() {
        return priority;
    }

    public void setPriority(Priority priority) {
        this.priority = priority;
    }

    public int getTimeoutSec() {
        return timeoutSec;
    }

    public void setTimeoutSec(int timeoutSec) {
        this.timeoutSec = timeoutSec;
    }

    public int getRetryLimit() {
        return retryLimit;
    }

    public void setRetryLimit(int retryLimit) {
        this.retryLimit = retryLimit;
    }

    public int getRetryIntervalSec() {
        return retryIntervalSec;
    }

    public void setRetryIntervalSec(int retryIntervalSec) {
        this.retryIntervalSec = retryIntervalSec;
    }

    public boolean isRetryBackoff() {
        return retryBackoff;
    }

    public void setRetryBackoff(boolean retryBackoff) {
        this.retryBackoff = retryBackoff;
    }

    public int getAlertAfterFails() {
        return alertAfterFails;
    }

    public void setAlertAfterFails(int alertAfterFails) {
        this.alertAfterFails = alertAfterFails;
    }

    public int getAlertSilenceSec() {
        return alertSilenceSec;
    }

    public void setAlertSilenceSec(int alertSilenceSec) {
        this.alertSilenceSec = alertSilenceSec;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public LocalDateTime getNextRunTime() {
        return nextRunTime;
    }

    public void setNextRunTime(LocalDateTime nextRunTime) {
        this.nextRunTime = nextRunTime;
    }

    public int getConsecutiveFails() {
        return consecutiveFails;
    }

    public void setConsecutiveFails(int consecutiveFails) {
        this.consecutiveFails = consecutiveFails;
    }

    public LocalDateTime getLastAlertTime() {
        return lastAlertTime;
    }

    public void setLastAlertTime(LocalDateTime lastAlertTime) {
        this.lastAlertTime = lastAlertTime;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
