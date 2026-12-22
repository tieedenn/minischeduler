package com.minischeduler.notify;

import com.minischeduler.dao.NotificationDao;
import com.minischeduler.dao.jdbc.JdbcNotificationDao;
import com.minischeduler.model.Notification;
import com.minischeduler.model.NotifyStatus;

import java.util.Objects;

/**
 * 数据库通知渠道：把通知写入 t_notification，channel 固定为 DB。
 *
 * <p>这是 notify 包中唯一允许使用 DAO 的类（规格书 5.1 的明确例外）。
 */
public class DbNotifyChannel implements NotifyChannel {

    private static final int MAX_CONTENT_LENGTH = 500;

    private final NotificationDao notificationDao;

    public DbNotifyChannel(NotificationDao notificationDao) {
        this.notificationDao = Objects.requireNonNull(notificationDao, "notificationDao");
    }

    public DbNotifyChannel() {
        this(new JdbcNotificationDao());
    }

    @Override
    public String name() {
        return "DB";
    }

    @Override
    public boolean send(Notification notification) {
        try {
            String content = notification.getContent();
            if (content != null && content.length() > MAX_CONTENT_LENGTH) {
                notification.setContent(content.substring(0, MAX_CONTENT_LENGTH));
            }
            notification.setChannel(name());
            notification.setStatus(NotifyStatus.SUCCESS);
            notificationDao.insert(notification);
            return true;
        } catch (RuntimeException e) {
            notification.setStatus(NotifyStatus.FAILED);
            System.err.println("数据库通知写入失败: " + e.getMessage());
            return false;
        }
    }
}
