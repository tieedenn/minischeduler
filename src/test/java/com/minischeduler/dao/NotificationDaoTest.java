package com.minischeduler.dao;

import com.minischeduler.dao.jdbc.JdbcNotificationDao;
import com.minischeduler.dao.jdbc.JdbcTaskDao;
import com.minischeduler.dao.jdbc.JdbcTaskRunDao;
import com.minischeduler.model.Notification;
import com.minischeduler.model.NotifyStatus;
import com.minischeduler.model.Role;
import com.minischeduler.model.RunStatus;
import com.minischeduler.model.Task;
import com.minischeduler.model.TaskRun;
import com.minischeduler.model.TriggerSource;
import com.minischeduler.model.User;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * IT07：NotificationDao 集成测试（对应 JdbcNotificationDao，表 t_notification）。
 */
public class NotificationDaoTest extends BaseJdbcTest {

    private NotificationDao notificationDao;
    private TaskRunDao runDao;
    private TaskDao taskDao;
    private User owner;
    private User other;
    private Task task;

    @Before
    public void setUp() {
        notificationDao = new JdbcNotificationDao();
        runDao = new JdbcTaskRunDao();
        taskDao = new JdbcTaskDao();
        owner = insertUser("owner", Role.DEVELOPER);
        other = insertUser("other", Role.DEVELOPER);
        task = newTask(owner.getId(), "alarm_task");
        taskDao.insert(task);
    }

    /** 插入一条执行记录，供通知的 run_id 外键引用。 */
    private TaskRun insertFailedRun() {
        TaskRun run = new TaskRun();
        run.setTaskId(task.getId());
        run.setTriggerSource(TriggerSource.SCHEDULE);
        run.setStatus(RunStatus.FAILED);
        run.setAttemptNo(1);
        runDao.insert(run);
        return run;
    }

    /** 构造通知对象；runId 可传 null。 */
    private Notification newNotification(long userId, long taskId, Long runId, NotifyStatus status) {
        Notification notification = new Notification();
        notification.setUserId(userId);
        notification.setTaskId(taskId);
        notification.setRunId(runId);
        notification.setChannel("CONSOLE");
        notification.setContent("任务连续失败告警");
        notification.setStatus(status);
        return notification;
    }

    @Test
    public void test_insert_andFindRecentByUserId_fieldsComplete() {
        TaskRun run = insertFailedRun();
        Notification notification = newNotification(owner.getId(), task.getId(), run.getId(), NotifyStatus.SUCCESS);

        long id = notificationDao.insert(notification);
        assertTrue(id > 0);
        assertEquals(id, notification.getId());

        List<Notification> list = notificationDao.findRecentByUserId(owner.getId(), 10);
        assertEquals(1, list.size());
        Notification loaded = list.get(0);
        assertEquals(id, loaded.getId());
        assertEquals(owner.getId(), loaded.getUserId());
        assertEquals(task.getId(), loaded.getTaskId());
        assertEquals(Long.valueOf(run.getId()), loaded.getRunId());
        assertEquals("CONSOLE", loaded.getChannel());
        assertEquals("任务连续失败告警", loaded.getContent());
        assertEquals(NotifyStatus.SUCCESS, loaded.getStatus());
        assertNotNull(loaded.getCreatedAt());
    }

    @Test
    public void test_insert_nullRunId_roundTrip() {
        Notification notification = newNotification(owner.getId(), task.getId(), null, NotifyStatus.FAILED);
        notificationDao.insert(notification);

        List<Notification> list = notificationDao.findRecentByUserId(owner.getId(), 10);
        assertEquals(1, list.size());
        assertNull("run_id 写入 NULL 后读出仍应为 null", list.get(0).getRunId());
        assertEquals(NotifyStatus.FAILED, list.get(0).getStatus());
    }

    @Test
    public void test_findRecentByUserId_descOrderLimitAndIsolation() {
        Notification n1 = newNotification(owner.getId(), task.getId(), null, NotifyStatus.SUCCESS);
        notificationDao.insert(n1);
        Notification n2 = newNotification(owner.getId(), task.getId(), null, NotifyStatus.SUCCESS);
        notificationDao.insert(n2);
        Notification n3 = newNotification(owner.getId(), task.getId(), null, NotifyStatus.FAILED);
        notificationDao.insert(n3);

        Task otherTask = newTask(other.getId(), "other_task");
        taskDao.insert(otherTask);
        Notification otherNotification = newNotification(other.getId(), otherTask.getId(), null, NotifyStatus.SUCCESS);
        notificationDao.insert(otherNotification);

        // limit=2 应返回最新的两条，且按 id 倒序
        List<Notification> topTwo = notificationDao.findRecentByUserId(owner.getId(), 2);
        assertEquals(2, topTwo.size());
        assertEquals(n3.getId(), topTwo.get(0).getId());
        assertEquals(n2.getId(), topTwo.get(1).getId());

        List<Notification> all = notificationDao.findRecentByUserId(owner.getId(), 10);
        assertEquals(3, all.size());
        assertEquals(n3.getId(), all.get(0).getId());
        assertEquals(n2.getId(), all.get(1).getId());
        assertEquals(n1.getId(), all.get(2).getId());
        for (Notification notification : all) {
            assertEquals("只返回该用户自己的通知", owner.getId(), notification.getUserId());
        }

        List<Notification> otherList = notificationDao.findRecentByUserId(other.getId(), 10);
        assertEquals(1, otherList.size());
        assertEquals(otherNotification.getId(), otherList.get(0).getId());

        assertTrue(notificationDao.findRecentByUserId(999999L, 10).isEmpty());
    }
}
