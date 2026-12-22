package com.minischeduler.dao;

import com.minischeduler.dao.jdbc.JdbcTagDao;
import com.minischeduler.dao.jdbc.JdbcTaskDao;
import com.minischeduler.exception.DaoException;
import com.minischeduler.model.Priority;
import com.minischeduler.model.Role;
import com.minischeduler.model.ScheduleType;
import com.minischeduler.model.Task;
import com.minischeduler.model.TaskType;
import com.minischeduler.model.TriggerMode;
import com.minischeduler.model.User;
import org.junit.Before;
import org.junit.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * IT02：TaskDao 集成测试（对应 JdbcTaskDao）。
 */
public class TaskDaoTest extends BaseJdbcTest {

    private TaskDao taskDao;
    private TagDao tagDao;
    private User owner;
    private User other;

    @Before
    public void setUp() {
        taskDao = new JdbcTaskDao();
        tagDao = new JdbcTagDao();
        owner = insertUser("owner", Role.DEVELOPER);
        other = insertUser("other", Role.DEVELOPER);
    }

    @Test
    public void test_insertAndFindById_allFieldsRoundTrip() {
        LocalDateTime nextRun = now();
        LocalDateTime lastAlert = now();
        Task task = newTask(owner.getId(), "backup", TriggerMode.SCHEDULE, true, nextRun);
        // 把除默认值以外的字段都改成非默认值，确保每个字段都真的写进了数据库
        task.setTaskType(TaskType.BUILTIN);
        task.setParams("PRINT:hello");
        task.setScheduleType(ScheduleType.DAILY);
        task.setScheduleExpr("03:30");
        task.setPriority(Priority.HIGH);
        task.setTimeoutSec(60);
        task.setRetryLimit(3);
        task.setRetryIntervalSec(10);
        task.setRetryBackoff(false);
        task.setAlertAfterFails(2);
        task.setAlertSilenceSec(600);
        task.setConsecutiveFails(1);
        task.setLastAlertTime(lastAlert);

        long id = taskDao.insert(task);
        assertTrue(id > 0);
        assertEquals(id, task.getId());

        Task loaded = taskDao.findById(id);
        assertNotNull(loaded);
        assertEquals(id, loaded.getId());
        assertEquals(owner.getId(), loaded.getUserId());
        assertEquals("backup", loaded.getName());
        assertEquals(TaskType.BUILTIN, loaded.getTaskType());
        assertEquals("PRINT:hello", loaded.getParams());
        assertEquals(TriggerMode.SCHEDULE, loaded.getTriggerMode());
        assertEquals(ScheduleType.DAILY, loaded.getScheduleType());
        assertEquals("03:30", loaded.getScheduleExpr());
        assertEquals(Priority.HIGH, loaded.getPriority());
        assertEquals(60, loaded.getTimeoutSec());
        assertEquals(3, loaded.getRetryLimit());
        assertEquals(10, loaded.getRetryIntervalSec());
        assertEquals(false, loaded.isRetryBackoff());
        assertEquals(2, loaded.getAlertAfterFails());
        assertEquals(600, loaded.getAlertSilenceSec());
        assertEquals(true, loaded.isEnabled());
        assertEquals(nextRun, loaded.getNextRunTime());
        assertEquals(1, loaded.getConsecutiveFails());
        assertEquals(lastAlert, loaded.getLastAlertTime());
        assertNotNull(loaded.getCreatedAt());
        assertNotNull(loaded.getUpdatedAt());
    }

    @Test
    public void test_insertDependentTask_nullableFieldsRoundTrip() {
        Task task = newTask(owner.getId(), "after_dep", TriggerMode.DEPENDENT, true, null);
        long id = taskDao.insert(task);

        Task loaded = taskDao.findById(id);
        assertNotNull(loaded);
        assertEquals(TriggerMode.DEPENDENT, loaded.getTriggerMode());
        assertNull("DEPENDENT 任务没有调度方式", loaded.getScheduleType());
        assertNull("DEPENDENT 任务没有调度表达式", loaded.getScheduleExpr());
        assertNull("DEPENDENT 任务没有下次执行时间", loaded.getNextRunTime());
        assertNull("从未告警过时 last_alert_time 应为 NULL", loaded.getLastAlertTime());
    }

    @Test
    public void test_findByUserId_onlyOwnTasksOrderedByIdAsc() {
        Task first = newTask(owner.getId(), "first");
        taskDao.insert(first);
        Task second = newTask(owner.getId(), "second");
        taskDao.insert(second);
        taskDao.insert(newTask(other.getId(), "other_task"));

        List<Task> list = taskDao.findByUserId(owner.getId());
        assertEquals(2, list.size());
        assertEquals(first.getId(), list.get(0).getId());
        assertEquals(second.getId(), list.get(1).getId());
        for (Task task : list) {
            assertEquals(owner.getId(), task.getUserId());
        }
        assertTrue(taskDao.findByUserId(999999L).isEmpty());
    }

    @Test
    public void test_findAll_returnsAllTasksOrderedByIdAsc() {
        Task t1 = newTask(owner.getId(), "t1");
        taskDao.insert(t1);
        Task t2 = newTask(other.getId(), "t2");
        taskDao.insert(t2);
        Task t3 = newTask(owner.getId(), "t3");
        taskDao.insert(t3);

        List<Task> all = taskDao.findAll();
        assertEquals(3, all.size());
        assertEquals(t1.getId(), all.get(0).getId());
        assertEquals(t2.getId(), all.get(1).getId());
        assertEquals(t3.getId(), all.get(2).getId());
    }

    @Test
    public void test_findDueTasks_onlyEnabledScheduleTasksDue() {
        LocalDateTime base = now();

        // 到期且启用、SCHEDULE：应被查出（两条用于验证排序）
        Task dueLater = newTask(owner.getId(), "due_later", TriggerMode.SCHEDULE, true, base.minusMinutes(5));
        taskDao.insert(dueLater);
        Task dueEarlier = newTask(owner.getId(), "due_earlier", TriggerMode.SCHEDULE, true, base.minusMinutes(10));
        taskDao.insert(dueEarlier);

        // 停用但已到期：不应查出
        taskDao.insert(newTask(owner.getId(), "disabled_due", TriggerMode.SCHEDULE, false, base.minusMinutes(1)));
        // 启用但未到期：不应查出
        taskDao.insert(newTask(owner.getId(), "future", TriggerMode.SCHEDULE, true, base.plusMinutes(5)));
        // 启用、到期，但触发方式是 DEPENDENT：不应被调度器扫到
        taskDao.insert(newTask(owner.getId(), "dependent_due", TriggerMode.DEPENDENT, true, base.minusMinutes(1)));
        // 启用、SCHEDULE，但 next_run_time 为 NULL：不应查出
        taskDao.insert(newTask(owner.getId(), "no_next_time", TriggerMode.SCHEDULE, true, null));

        List<Task> due = taskDao.findDueTasks(base);
        assertEquals(2, due.size());
        assertEquals("到期时间更早的排在前面", dueEarlier.getId(), due.get(0).getId());
        assertEquals(dueLater.getId(), due.get(1).getId());
    }

    @Test
    public void test_update_overwritesAllEditableFieldsAndKeepsOwner() {
        Task task = newTask(owner.getId(), "before_update");
        taskDao.insert(task);

        LocalDateTime newNext = now().plusHours(1);
        LocalDateTime newAlert = now();
        task.setName("after_update");
        task.setTaskType(TaskType.HTTP);
        task.setParams("https://example.com/ping");
        task.setTriggerMode(TriggerMode.SCHEDULE);
        task.setScheduleType(ScheduleType.CRON);
        task.setScheduleExpr("0 2 * * *");
        task.setPriority(Priority.LOW);
        task.setTimeoutSec(15);
        task.setRetryLimit(2);
        task.setRetryIntervalSec(8);
        task.setRetryBackoff(false);
        task.setAlertAfterFails(3);
        task.setAlertSilenceSec(120);
        task.setEnabled(false);
        task.setNextRunTime(newNext);
        task.setConsecutiveFails(4);
        task.setLastAlertTime(newAlert);
        taskDao.update(task);

        Task loaded = taskDao.findById(task.getId());
        assertNotNull(loaded);
        assertEquals(task.getId(), loaded.getId());
        assertEquals("更新不应改变任务归属人", owner.getId(), loaded.getUserId());
        assertEquals("after_update", loaded.getName());
        assertEquals(TaskType.HTTP, loaded.getTaskType());
        assertEquals("https://example.com/ping", loaded.getParams());
        assertEquals(ScheduleType.CRON, loaded.getScheduleType());
        assertEquals("0 2 * * *", loaded.getScheduleExpr());
        assertEquals(Priority.LOW, loaded.getPriority());
        assertEquals(15, loaded.getTimeoutSec());
        assertEquals(2, loaded.getRetryLimit());
        assertEquals(8, loaded.getRetryIntervalSec());
        assertEquals(false, loaded.isRetryBackoff());
        assertEquals(3, loaded.getAlertAfterFails());
        assertEquals(120, loaded.getAlertSilenceSec());
        assertEquals(false, loaded.isEnabled());
        assertEquals(newNext, loaded.getNextRunTime());
        assertEquals(4, loaded.getConsecutiveFails());
        assertEquals(newAlert, loaded.getLastAlertTime());
    }

    @Test
    public void test_updateNextRunTime_onlyChangesNextRunTime() {
        Task task = newTask(owner.getId(), "next_time");
        taskDao.insert(task);

        LocalDateTime newNext = now().plusHours(2);
        taskDao.updateNextRunTime(task.getId(), newNext);

        Task loaded = taskDao.findById(task.getId());
        assertEquals(newNext, loaded.getNextRunTime());
        assertEquals("name", "next_time", loaded.getName());
        assertEquals("只更新 next_run_time，其他字段不变", true, loaded.isEnabled());

        // 传 null 表示清空（例如停用任务）
        taskDao.updateNextRunTime(task.getId(), null);
        assertNull(taskDao.findById(task.getId()).getNextRunTime());
    }

    @Test
    public void test_updateRuntimeState_updatesConsecutiveFailsAndLastAlertTime() {
        Task task = newTask(owner.getId(), "runtime_state");
        taskDao.insert(task);

        LocalDateTime alertTime = now();
        taskDao.updateRuntimeState(task.getId(), 3, alertTime);

        Task loaded = taskDao.findById(task.getId());
        assertEquals(3, loaded.getConsecutiveFails());
        assertEquals(alertTime, loaded.getLastAlertTime());

        // 失败计数清零、告警时间清空
        taskDao.updateRuntimeState(task.getId(), 0, null);
        loaded = taskDao.findById(task.getId());
        assertEquals(0, loaded.getConsecutiveFails());
        assertNull(loaded.getLastAlertTime());
    }

    @Test
    public void test_countEnabledByUserId_countsEnabledOnly() {
        taskDao.insert(newTask(owner.getId(), "enabled_1", TriggerMode.SCHEDULE, true, now()));
        taskDao.insert(newTask(owner.getId(), "enabled_2", TriggerMode.SCHEDULE, true, now()));
        taskDao.insert(newTask(owner.getId(), "disabled_1", TriggerMode.SCHEDULE, false, null));
        taskDao.insert(newTask(other.getId(), "other_enabled", TriggerMode.SCHEDULE, true, now()));

        assertEquals(2, taskDao.countEnabledByUserId(owner.getId()));
        assertEquals(1, taskDao.countEnabledByUserId(other.getId()));
        assertEquals(0, taskDao.countEnabledByUserId(999999L));
    }

    @Test
    public void test_insert_duplicateNameForSameUser_throwsDaoException() {
        taskDao.insert(newTask(owner.getId(), "same_name"));

        assertThrows(DaoException.class, () -> taskDao.insert(newTask(owner.getId(), "same_name")));

        // 不同用户可以有同名任务（唯一约束是 user_id + name）
        Task otherTask = newTask(other.getId(), "same_name");
        long id = taskDao.insert(otherTask);
        assertTrue(id > 0);
    }

    @Test
    public void test_findByTag_returnsOnlyCurrentUsersTaggedTasks() {
        Task tagged = newTask(owner.getId(), "tagged");
        taskDao.insert(tagged);
        Task plain = newTask(owner.getId(), "plain");
        taskDao.insert(plain);
        Task otherTagged = newTask(other.getId(), "other_tagged");
        taskDao.insert(otherTagged);

        long tagId = tagDao.findOrCreate("backup");
        tagDao.bind(tagged.getId(), tagId);
        tagDao.bind(otherTagged.getId(), tagId);

        List<Task> result = taskDao.findByTag(owner.getId(), "backup");
        assertEquals(1, result.size());
        assertEquals(tagged.getId(), result.get(0).getId());

        assertTrue(taskDao.findByTag(owner.getId(), "no_such_tag").isEmpty());
    }

    @Test
    public void test_deleteById_removesTask() {
        Task task = newTask(owner.getId(), "to_delete");
        taskDao.insert(task);

        taskDao.deleteById(task.getId());

        assertNull(taskDao.findById(task.getId()));
    }
}
