package com.minischeduler.service;

import com.minischeduler.service.impl.TaskServiceImpl;
import com.minischeduler.dao.DependencyDao;
import com.minischeduler.dao.NotificationDao;
import com.minischeduler.dao.TagDao;
import com.minischeduler.dao.TaskDao;
import com.minischeduler.dao.TaskRunDao;
import com.minischeduler.dao.BaseJdbcTest;
import com.minischeduler.dao.jdbc.JdbcDependencyDao;
import com.minischeduler.dao.jdbc.JdbcNotificationDao;
import com.minischeduler.dao.jdbc.JdbcTagDao;
import com.minischeduler.dao.jdbc.JdbcTaskDao;
import com.minischeduler.dao.jdbc.JdbcTaskRunDao;
import com.minischeduler.exception.BizException;
import com.minischeduler.model.Notification;
import com.minischeduler.model.NotifyStatus;
import com.minischeduler.model.Priority;
import com.minischeduler.model.Role;
import com.minischeduler.model.RunStatus;
import com.minischeduler.model.ScheduleType;
import com.minischeduler.model.Task;
import com.minischeduler.model.TaskRun;
import com.minischeduler.model.TaskType;
import com.minischeduler.model.TriggerMode;
import com.minischeduler.model.TriggerSource;
import com.minischeduler.model.User;
import org.junit.Before;
import org.junit.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * IT04：TaskService 集成测试（连接 minischeduler_test）。
 */
public class TaskServiceTest extends BaseJdbcTest {

    private TaskService taskService;
    private TaskDao taskDao;
    private TagDao tagDao;
    private DependencyDao dependencyDao;
    private TaskRunDao taskRunDao;
    private NotificationDao notificationDao;
    private User dev;
    private User other;
    private User admin;

    @Before
    public void setUp() {
        taskDao = new JdbcTaskDao();
        tagDao = new JdbcTagDao();
        dependencyDao = new JdbcDependencyDao();
        taskRunDao = new JdbcTaskRunDao();
        notificationDao = new JdbcNotificationDao();
        taskService = new TaskServiceImpl();
        dev = insertUser("dev_one", Role.DEVELOPER);
        other = insertUser("dev_two", Role.DEVELOPER);
        admin = insertUser("admin_one", Role.ADMIN);
    }

    private TaskForm scheduleForm(String name, String expr) {
        TaskForm form = new TaskForm();
        form.setName(name);
        form.setType(TaskType.BUILTIN);
        form.setParams("PRINT:" + name);
        form.setTriggerMode(TriggerMode.SCHEDULE);
        form.setScheduleType(ScheduleType.FIXED_RATE);
        form.setScheduleExpr(expr);
        return form;
    }

    @Test
    public void test_create_withTagsAndDependency_commitsAll() {
        Task prereq = taskService.create(dev, scheduleForm("前置任务", "60"));
        assertTrue(prereq.getId() > 0);
        assertNotNull(prereq.getNextRunTime());
        assertTrue(prereq.isEnabled());

        TaskForm depForm = new TaskForm();
        depForm.setName("后置任务");
        depForm.setType(TaskType.BUILTIN);
        depForm.setParams("PRINT:done");
        depForm.setTriggerMode(TriggerMode.DEPENDENT);
        depForm.setDepIds(List.of(prereq.getId()));
        depForm.setTags(List.of("daily", "backup", "daily"));

        Task dependent = taskService.create(dev, depForm);
        assertTrue(dependent.getId() > prereq.getId());
        assertNull(dependent.getNextRunTime());
        assertEquals(TriggerMode.DEPENDENT, dependent.getTriggerMode());
        assertEquals(List.of("daily", "backup"), dependent.getTags());
        assertEquals(List.of(prereq.getId()), dependent.getDepIds());
        assertEquals(List.of(prereq.getId()), dependencyDao.findPrereqIds(dependent.getId()));
        assertEquals(2, tagDao.findByTaskId(dependent.getId()).size());
    }

    @Test
    public void test_create_duplicateName_throws409() {
        taskService.create(dev, scheduleForm("同名任务", "30"));
        BizException e = assertThrows(BizException.class,
                () -> taskService.create(dev, scheduleForm("同名任务", "60")));
        assertEquals(409, e.getCode());
    }

    @Test
    public void test_create_invalidFields_throwsExpectedCode() {
        TaskForm badTimeout = scheduleForm("超时非法", "30");
        badTimeout.setTimeout(0);
        assertEquals(422, assertThrows(BizException.class,
                () -> taskService.create(dev, badTimeout)).getCode());

        TaskForm badRetry = scheduleForm("重试非法", "30");
        badRetry.setRetry(6);
        assertEquals(422, assertThrows(BizException.class,
                () -> taskService.create(dev, badRetry)).getCode());

        TaskForm depNoDeps = new TaskForm();
        depNoDeps.setName("无前置依赖");
        depNoDeps.setType(TaskType.BUILTIN);
        depNoDeps.setParams("PRINT:x");
        depNoDeps.setTriggerMode(TriggerMode.DEPENDENT);
        assertEquals(422, assertThrows(BizException.class,
                () -> taskService.create(dev, depNoDeps)).getCode());

        TaskForm oncePast = scheduleForm("过期一次性", "30");
        oncePast.setScheduleType(ScheduleType.ONCE);
        oncePast.setScheduleExpr(LocalDateTime.now().minusMinutes(1).withNano(0)
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        assertEquals(422, assertThrows(BizException.class,
                () -> taskService.create(dev, oncePast)).getCode());

        TaskForm cronNever = scheduleForm("永不命中", "0 0 30 2 *");
        cronNever.setScheduleType(ScheduleType.CRON);
        assertEquals(422, assertThrows(BizException.class,
                () -> taskService.create(dev, cronNever)).getCode());
    }

    @Test
    public void test_delete_taskWithRunsTagsAndNotifications_cascadeCleanup() {
        TaskForm form = scheduleForm("待删除任务", "30");
        form.setTags(List.of("cleanup"));
        Task task = taskService.create(dev, form);

        TaskRun run = new TaskRun();
        run.setTaskId(task.getId());
        run.setTriggerSource(TriggerSource.MANUAL);
        run.setStatus(RunStatus.SUCCESS);
        run.setAttemptNo(1);
        taskRunDao.insert(run);

        Notification notification = new Notification();
        notification.setUserId(dev.getId());
        notification.setTaskId(task.getId());
        notification.setRunId(run.getId());
        notification.setChannel("DB");
        notification.setContent("测试通知");
        notification.setStatus(NotifyStatus.SUCCESS);
        notificationDao.insert(notification);

        taskService.delete(dev, task.getId());

        assertNull(taskDao.findById(task.getId()));
        assertTrue(taskRunDao.findRecentByTaskId(task.getId(), 10).isEmpty());
        assertTrue(tagDao.findByTaskId(task.getId()).isEmpty());
        assertTrue(notificationDao.findRecentByUserId(dev.getId(), 10).isEmpty());
    }

    @Test
    public void test_permission_otherDeveloperDenied_adminAllowed() {
        Task task = taskService.create(dev, scheduleForm("权限任务", "30"));

        assertEquals(403, assertThrows(BizException.class,
                () -> taskService.get(other, task.getId())).getCode());
        assertEquals(403, assertThrows(BizException.class,
                () -> taskService.update(other, task.getId(), new TaskForm())).getCode());
        assertEquals(403, assertThrows(BizException.class,
                () -> taskService.delete(other, task.getId())).getCode());

        // 管理员可以查看并管理他人任务
        Task got = taskService.get(admin, task.getId());
        assertEquals("权限任务", got.getName());
        // 普通开发者使用 all=true 查看全部任务返回 403
        assertEquals(403, assertThrows(BizException.class,
                () -> taskService.list(dev, null, null, true)).getCode());
        assertEquals(1, taskService.list(admin, null, null, true).size());
    }

    @Test
    public void test_update_tagsAndSchedule_recomputesNextRunTime() {
        Task task = taskService.create(dev, scheduleForm("更新任务", "30"));
        LocalDateTime oldNext = task.getNextRunTime();

        TaskForm update = new TaskForm();
        update.setName("更新任务-改名");
        update.setTimeout(120);
        update.setTags(List.of("newtag"));
        Task updated = taskService.update(dev, task.getId(), update);
        assertEquals("更新任务-改名", updated.getName());
        assertEquals(120, updated.getTimeoutSec());
        assertEquals(List.of("newtag"), updated.getTags());
        assertEquals("只改非调度字段时下次执行时间不变", oldNext, updated.getNextRunTime());

        TaskForm scheduleUpdate = new TaskForm();
        scheduleUpdate.setScheduleExpr("600");
        Task rescheduled = taskService.update(dev, task.getId(), scheduleUpdate);
        assertTrue("修改调度表达式后应重新计算 nextRunTime",
                rescheduled.getNextRunTime().isAfter(oldNext.plusSeconds(60)));
        assertEquals("600", rescheduled.getScheduleExpr());

        TaskForm clearTags = new TaskForm();
        clearTags.setTags(List.of());
        assertTrue(taskService.update(dev, task.getId(), clearTags).getTags().isEmpty());
    }

    @Test
    public void test_enableDisable_updatesStateAndNextRunTime() {
        Task task = taskService.create(dev, scheduleForm("启停任务", "30"));
        taskService.disable(dev, task.getId());
        Task disabled = taskService.get(dev, task.getId());
        assertFalse(disabled.isEnabled());
        assertNull(disabled.getNextRunTime());

        taskService.enable(dev, task.getId());
        Task enabled = taskService.get(dev, task.getId());
        assertTrue(enabled.isEnabled());
        assertNotNull(enabled.getNextRunTime());

        assertEquals(409, assertThrows(BizException.class,
                () -> taskService.enable(dev, task.getId())).getCode());
    }

    @Test
    public void test_dependencyCycleAndIdempotentAdd() {
        Task a = taskService.create(dev, scheduleForm("A", "30"));
        Task b = taskService.create(dev, scheduleForm("B", "30"));

        // B 依赖 A
        taskService.addDependency(dev, b.getId(), a.getId());
        // 重复添加幂等成功
        taskService.addDependency(dev, b.getId(), a.getId());
        assertEquals(List.of(a.getId()), dependencyDao.findPrereqIds(b.getId()));

        // A 依赖 B 会成环 A -> B -> A
        BizException cycle = assertThrows(BizException.class,
                () -> taskService.addDependency(dev, a.getId(), b.getId()));
        assertEquals(422, cycle.getCode());
        assertTrue(cycle.getMessage().contains("成环"));

        // 自依赖
        assertEquals(422, assertThrows(BizException.class,
                () -> taskService.addDependency(dev, a.getId(), a.getId())).getCode());

        taskService.removeDependency(dev, b.getId(), a.getId());
        assertTrue(dependencyDao.findPrereqIds(b.getId()).isEmpty());
        assertEquals(404, assertThrows(BizException.class,
                () -> taskService.removeDependency(dev, b.getId(), a.getId())).getCode());
    }

    @Test
    public void test_update_dependentTask_switchToScheduleClearsDeps() {
        Task prereq = taskService.create(dev, scheduleForm("前置", "30"));
        TaskForm depForm = new TaskForm();
        depForm.setName("依赖任务");
        depForm.setType(TaskType.BUILTIN);
        depForm.setParams("PRINT:dep");
        depForm.setTriggerMode(TriggerMode.DEPENDENT);
        depForm.setDepIds(List.of(prereq.getId()));
        Task dependent = taskService.create(dev, depForm);

        TaskForm switchForm = new TaskForm();
        switchForm.setTriggerMode(TriggerMode.SCHEDULE);
        switchForm.setScheduleType(ScheduleType.DAILY);
        switchForm.setScheduleExpr("02:30");
        Task switched = taskService.update(dev, dependent.getId(), switchForm);

        assertEquals(TriggerMode.SCHEDULE, switched.getTriggerMode());
        assertEquals(ScheduleType.DAILY, switched.getScheduleType());
        assertEquals("02:30", switched.getScheduleExpr());
        assertNotNull(switched.getNextRunTime());
        assertTrue(dependencyDao.findPrereqIds(dependent.getId()).isEmpty());
    }
}
