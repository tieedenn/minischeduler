package com.minischeduler.model;

import java.time.LocalDateTime;

/**
 * 失败告警通知记录，对应 t_notification 表。
 * runId 使用包装类 Long，因为可能为 NULL。
 */
public class Notification {

    private long id;                       // 主键，自增
    private long userId;                   // 接收通知的用户 id（任务所属用户）
    private long taskId;                   // 触发通知的任务 id
    private Long runId;                    // 关联的执行记录 id，可为 null
    private String channel;                // 通知渠道标识，如 CONSOLE / DB
    private String content;                // 通知正文
    private NotifyStatus status;           // 该渠道的发送结果：SUCCESS / FAILED
    private LocalDateTime createdAt;       // 创建时间，由数据库默认值生成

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
