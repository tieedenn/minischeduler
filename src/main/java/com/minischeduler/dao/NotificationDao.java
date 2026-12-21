package com.minischeduler.dao;

import com.minischeduler.model.Notification;

import java.util.List;

/**
 * 失败告警通知表 t_notification 的数据访问接口。
 */
public interface NotificationDao {

    /**
     * 插入一条通知记录（id 由数据库自增生成）。
     *
     * @param notification 待插入通知，至少填好 userId、taskId、channel、content、status
     * @return 数据库生成的自增主键 id，同时回填到 notification.id
     */
    long insert(Notification notification);

    /**
     * 查询某个用户最近的通知记录，按 id 倒序（最新的在前）。
     *
     * @param userId 接收通知的用户 id
     * @param limit  最多返回条数
     * @return 通知列表（没有时返回空列表）
     */
    List<Notification> findRecentByUserId(long userId, int limit);
}
