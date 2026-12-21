package com.minischeduler.service;

import com.minischeduler.model.Priority;
import com.minischeduler.model.ScheduleType;
import com.minischeduler.model.TaskType;
import com.minischeduler.model.TriggerMode;

import java.util.List;

/**
 * TASK_ADD / TASK_UPDATE 的参数对象，字段与 F02 字段表一一对应。
 *
 * <p>null 表示“调用方没有提供该字段”：
 * create 时必填字段为 null → Service 抛 400；可选字段为 null → 取 F02 默认值；
 * update 时 null → 不修改该字段，非 null → 校验后更新。
 * tags / depIds 在 update 时约定：null 不动，空列表表示清空。
 */
public class TaskForm {

    private String name;              // 必填，1~64 字符
    private TaskType type;            // 必填
    private String params;            // 必填，<=1024 字符

    private TriggerMode triggerMode;  // 可选，默认 SCHEDULE
    private ScheduleType scheduleType; // SCHEDULE 时必填（创建时）
    private String scheduleExpr;      // SCHEDULE 时必填（创建时）
    private Priority priority;        // 可选，默认 NORMAL
    private Integer timeout;          // 可选，默认 30，范围 1~3600
    private Integer retry;            // 可选，默认 0，范围 0~5
    private Integer retryInterval;    // 可选，默认 5，范围 1~3600
    private Boolean backoff;          // 可选，默认 true（1 指数退避 / 0 固定间隔）
    private Integer alertAfter;       // 可选，默认 1，范围 1~10
    private Integer alertSilence;     // 可选，默认 300，范围 0~86400
    private List<String> tags;        // 可选，最多 5 个，每个 1~32 字符
    private List<Long> depIds;        // DEPENDENT 时必填，最多 10 个前置任务 id

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public TaskType getType() { return type; }
    public void setType(TaskType type) { this.type = type; }

    public String getParams() { return params; }
    public void setParams(String params) { this.params = params; }

    public TriggerMode getTriggerMode() { return triggerMode; }
    public void setTriggerMode(TriggerMode triggerMode) { this.triggerMode = triggerMode; }

    public ScheduleType getScheduleType() { return scheduleType; }
    public void setScheduleType(ScheduleType scheduleType) { this.scheduleType = scheduleType; }

    public String getScheduleExpr() { return scheduleExpr; }
    public void setScheduleExpr(String scheduleExpr) { this.scheduleExpr = scheduleExpr; }

    public Priority getPriority() { return priority; }
    public void setPriority(Priority priority) { this.priority = priority; }

    public Integer getTimeout() { return timeout; }
    public void setTimeout(Integer timeout) { this.timeout = timeout; }

    public Integer getRetry() { return retry; }
    public void setRetry(Integer retry) { this.retry = retry; }

    public Integer getRetryInterval() { return retryInterval; }
    public void setRetryInterval(Integer retryInterval) { this.retryInterval = retryInterval; }

    public Boolean getBackoff() { return backoff; }
    public void setBackoff(Boolean backoff) { this.backoff = backoff; }

    public Integer getAlertAfter() { return alertAfter; }
    public void setAlertAfter(Integer alertAfter) { this.alertAfter = alertAfter; }

    public Integer getAlertSilence() { return alertSilence; }
    public void setAlertSilence(Integer alertSilence) { this.alertSilence = alertSilence; }

    public List<String> getTags() { return tags; }
    public void setTags(List<String> tags) { this.tags = tags; }

    public List<Long> getDepIds() { return depIds; }
    public void setDepIds(List<Long> depIds) { this.depIds = depIds; }
}
