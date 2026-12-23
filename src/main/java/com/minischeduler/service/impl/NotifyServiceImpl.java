package com.minischeduler.service.impl;

import com.minischeduler.service.NotifyService;
import com.minischeduler.model.Notification;
import com.minischeduler.model.Task;
import com.minischeduler.model.TaskRun;
import com.minischeduler.notify.ConsoleNotifyChannel;
import com.minischeduler.notify.DbNotifyChannel;
import com.minischeduler.notify.NotifyChannel;

import java.util.List;
import java.util.Objects;

/**
 * 通知服务实现（F05）：组装告警内容并依次调用全部通知渠道。
 *
 * <p>默认渠道为控制台（CONSOLE）与数据库（DB）；每个渠道使用独立的 Notification 对象，
 * 单个渠道抛异常只记录日志，不影响其他渠道。
 */
public class NotifyServiceImpl implements NotifyService {

    /** 通知正文中错误摘要的最大长度。 */
    private static final int MAX_ERROR_SUMMARY = 200;

    private final List<NotifyChannel> channels;

    public NotifyServiceImpl() {
        this(List.of(new ConsoleNotifyChannel(), new DbNotifyChannel()));
    }

    public NotifyServiceImpl(List<NotifyChannel> channels) {
        this.channels = List.copyOf(Objects.requireNonNull(channels, "channels"));
    }

    @Override
    public void sendFailure(Task task, TaskRun run) {
        if (task == null || run == null) {
            return;
        }
        String content = buildContent(task, run);
        for (NotifyChannel channel : channels) {
            Notification notification = new Notification();
            notification.setUserId(task.getUserId());
            notification.setTaskId(task.getId());
            notification.setRunId(run.getId());
            notification.setChannel(channel.name());
            notification.setContent(content);
            try {
                boolean ok = channel.send(notification);
                if (!ok) {
                    System.err.println("[通知] 渠道 " + channel.name()
                            + " 发送失败，任务=" + task.getId() + " 记录=" + run.getId());
                }
            } catch (RuntimeException e) {
                // 单个渠道异常不得影响其他渠道与任务状态
                System.err.println("[通知] 渠道 " + channel.name() + " 发送异常: " + e.getMessage());
            }
        }
    }

    /** 组装通知正文：任务名、执行记录 id、最终状态、尝试次数、错误摘要（≤200 字符）。 */
    private static String buildContent(Task task, TaskRun run) {
        String error = run.getErrorMsg() == null ? "" : run.getErrorMsg().trim();
        if (error.length() > MAX_ERROR_SUMMARY) {
            error = error.substring(0, MAX_ERROR_SUMMARY);
        }
        return "任务[" + task.getName() + "] 最终失败：记录#" + run.getId()
                + " 状态=" + run.getStatus()
                + " 尝试次数=" + run.getAttemptNo()
                + " 错误=" + error;
    }
}
