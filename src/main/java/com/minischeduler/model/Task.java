package com.minischeduler.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 定时任务，对应 t_task 表。
 *
 * <p>字段分四类：
 * 基本信息（id ~ params）、调度方式（triggerMode ~ scheduleExpr）、
 * 执行与告警配置（priority ~ alertSilenceSec）、运行状态（enabled ~ updatedAt）。
 * 运行时状态字段由服务端维护，创建后一般不再随表单修改。
 */
public class Task {

    private long id;                       // 主键，自增
    private long userId;                   // 所属用户 id（t_user.id）
    private String name;                   // 任务名，同一用户下唯一
    private TaskType taskType;             // 任务类型：SHELL / HTTP / BUILTIN
    private String params;                 // 类型相关参数，如命令原文、URL 或 PRINT:hello

    private TriggerMode triggerMode;       // 触发方式：SCHEDULE 定时 / DEPENDENT 依赖前置任务
    private ScheduleType scheduleType;     // 调度方式，仅 SCHEDULE 任务有值，DEPENDENT 为 null
    private String scheduleExpr;           // 调度表达式，含义随 scheduleType 变化，DEPENDENT 为 null

    private Priority priority;             // 排队优先级：HIGH / NORMAL / LOW
    private int timeoutSec;                // 单次执行超时秒数
    private int retryLimit;                // 失败后最多重试次数（不含首次执行）
    private int retryIntervalSec;          // 重试基础间隔秒数
    private boolean retryBackoff;          // true 指数退避，false 固定间隔
    private int alertAfterFails;           // 连续失败达到该次数才发送告警
    private int alertSilenceSec;           // 两次告警之间的最小间隔秒数（静默期）

    private boolean enabled;               // 是否启用；停用后不参与调度与依赖触发
    private LocalDateTime nextRunTime;     // 下次计划执行时间；DEPENDENT 或停用时为 null
    private int consecutiveFails;          // 连续失败次数，成功一次即清零
    private LocalDateTime lastAlertTime;   // 最近一次发送告警的时间，可为 null
    private LocalDateTime createdAt;       // 创建时间，由数据库默认值生成
    private LocalDateTime updatedAt;       // 最后更新时间，由数据库 ON UPDATE 自动维护

    // 以下两个字段不对应数据库列，仅在 TaskService.get 查询详情时填充，供 TASK_GET 返回 tags 与 deps
    private List<String> tags;             // 任务绑定的标签名列表
    private List<Long> depIds;             // 任务的前置任务 id 列表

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

    public List<String> getTags() {
        return tags;
    }

    public void setTags(List<String> tags) {
        this.tags = tags;
    }

    public List<Long> getDepIds() {
        return depIds;
    }

    public void setDepIds(List<Long> depIds) {
        this.depIds = depIds;
    }
}
