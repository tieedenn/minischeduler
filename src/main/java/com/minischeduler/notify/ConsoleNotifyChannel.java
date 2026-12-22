package com.minischeduler.notify;

import com.minischeduler.model.Notification;
import com.minischeduler.model.NotifyStatus;

/**
 * 控制台通知渠道：在服务端控制台打印一行告警信息，不写数据库。
 */
public class ConsoleNotifyChannel implements NotifyChannel {

    @Override
    public String name() {
        return "CONSOLE";
    }

    @Override
    public boolean send(Notification notification) {
        try {
            System.out.println("[通知][CONSOLE] 用户=" + notification.getUserId()
                    + " 任务=" + notification.getTaskId()
                    + " 记录=" + notification.getRunId()
                    + " 内容=" + notification.getContent());
            notification.setChannel(name());
            notification.setStatus(NotifyStatus.SUCCESS);
            return true;
        } catch (Exception e) {
            notification.setStatus(NotifyStatus.FAILED);
            System.err.println("控制台通知发送失败: " + e.getMessage());
            return false;
        }
    }
}
