package com.minischeduler.model;

import java.time.LocalDateTime;

/**
 * 任务执行记录，对应 t_task_run 表，每次尝试一条。
 * durationMs、exitCode 使用包装类 Integer，因为未结束或跳过时可为 NULL。
 */
public class TaskRun {

    private long id;                       // 主键，自增
    private long taskId;                   // 所属任务 id（t_task.id）
    private TriggerSource triggerSource;   // 触发来源：SCHEDULE / MANUAL / DEPENDENCY
    private RunStatus status;              // 执行状态：RUNNING 或五种终态
    private int attemptNo;                 // 第几次尝试，从 1 开始（首次执行 1，重试递增）
    private SkipReason skipReason;         // 仅 SKIPPED 时有值，如 ALREADY_RUNNING；其余为 null
    private LocalDateTime startTime;       // 开始时间；SKIPPED/REJECTED 可为 null
    private LocalDateTime endTime;         // 结束时间；未结束时为 null
    private Integer durationMs;            // 耗时毫秒；未结束时为 null
    private Integer exitCode;              // 进程退出码（SHELL）；不适用或未结束时为 null
    private String output;                 // 标准输出摘要，最长 2000 字符
    private String errorMsg;               // 失败/超时原因，最长 500 字符
    private LocalDateTime createdAt;       // 记录创建时间，由数据库默认值生成

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public long getTaskId() {
        return taskId;
    }

    public void setTaskId(long taskId) {
        this.taskId = taskId;
    }

    public TriggerSource getTriggerSource() {
        return triggerSource;
    }

    public void setTriggerSource(TriggerSource triggerSource) {
        this.triggerSource = triggerSource;
    }

    public RunStatus getStatus() {
        return status;
    }

    public void setStatus(RunStatus status) {
        this.status = status;
    }

    public int getAttemptNo() {
        return attemptNo;
    }

    public void setAttemptNo(int attemptNo) {
        this.attemptNo = attemptNo;
    }

    public SkipReason getSkipReason() {
        return skipReason;
    }

    public void setSkipReason(SkipReason skipReason) {
        this.skipReason = skipReason;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public void setStartTime(LocalDateTime startTime) {
        this.startTime = startTime;
    }

    public LocalDateTime getEndTime() {
        return endTime;
    }

    public void setEndTime(LocalDateTime endTime) {
        this.endTime = endTime;
    }

    public Integer getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(Integer durationMs) {
        this.durationMs = durationMs;
    }

    public Integer getExitCode() {
        return exitCode;
    }

    public void setExitCode(Integer exitCode) {
        this.exitCode = exitCode;
    }

    public String getOutput() {
        return output;
    }

    public void setOutput(String output) {
        this.output = output;
    }

    public String getErrorMsg() {
        return errorMsg;
    }

    public void setErrorMsg(String errorMsg) {
        this.errorMsg = errorMsg;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
