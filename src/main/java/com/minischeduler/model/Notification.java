package com.minischeduler.model;

import java.time.LocalDateTime;

/**
 * 失败告警通知记录，对应 t_notification 表。
 * runId 使用包装类 Long，因为可能为 NULL。
 */
public class Notification {

    private long id;
    private long userId;
    private long taskId;
    private Long runId;
    private String channel;
    private String content;
    private NotifyStatus status;
    private LocalDateTime createdAt;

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

    public long getTaskId() {
        return taskId;
    }

    public void setTaskId(long taskId) {
        this.taskId = taskId;
    }

    public Long getRunId() {
        return runId;
    }

    public void setRunId(Long runId) {
        this.runId = runId;
    }

    public String getChannel() {
        return channel;
    }

    public void setChannel(String channel) {
        this.channel = channel;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public NotifyStatus getStatus() {
        return status;
    }

    public void setStatus(NotifyStatus status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
