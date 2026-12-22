package com.minischeduler.notify;

import com.minischeduler.model.Notification;

/**
 * 通知渠道接口（策略模式）：一个实现对应一种发送方式（控制台 / 数据库）。
 *
 * <p>约定：发送失败返回 false 并记录日志，不向调用方抛异常，
 * 避免单个渠道失败影响其他渠道或任务状态。
 */
public interface NotifyChannel {

    /** 渠道名称，写入 t_notification.channel，如 CONSOLE / DB。 */
    String name();

    /**
     * 发送一条通知。
     *
     * @param notification 通知内容（userId、taskId、runId、content 等）
     * @return true 发送成功；false 发送失败（不抛异常）
     */
    boolean send(Notification notification);
}
