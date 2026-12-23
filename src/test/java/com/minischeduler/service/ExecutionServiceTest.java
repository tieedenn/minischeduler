package com.minischeduler.service;

import com.minischeduler.service.impl.ExecutionServiceImpl;
import com.minischeduler.service.impl.NotifyServiceImpl;
import com.minischeduler.dao.BaseJdbcTest;
import com.minischeduler.dao.DependencyDao;
import com.minischeduler.dao.NotificationDao;
import com.minischeduler.dao.TaskDao;
import com.minischeduler.dao.TaskRunDao;
import com.minischeduler.dao.jdbc.JdbcDependencyDao;
import com.minischeduler.dao.jdbc.JdbcNotificationDao;
import com.minischeduler.dao.jdbc.JdbcTaskDao;
import com.minischeduler.dao.jdbc.JdbcTaskRunDao;
import com.minischeduler.model.Notification;
import com.minischeduler.model.Role;
import com.minischeduler.model.RunStatus;
import com.minischeduler.model.ScheduleType;
import com.minischeduler.model.SkipReason;
import com.minischeduler.model.Task;
import com.minischeduler.model.TaskRun;
import com.minischeduler.model.TaskType;
import com.minischeduler.model.TriggerMode;
import com.minischeduler.model.TriggerSource;
import com.minischeduler.model.User;
import com.minischeduler.util.RunningTaskRegistry;
import com.minischeduler.util.ThreadPoolManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * IT08：ExecutionService 集成测试（连接 minischeduler_test）。
 *
 * <p>覆盖：成功执行、失败重试、超时中断、并发防重 SKIPPED、告警阈值与静默期、成功后触发下游依赖。
 */
public class ExecutionServiceTest extends BaseJdbcTest {

    private ThreadPoolManager pool;
    private RunningTaskRegistry registry;
    private TaskDao taskDao;
    private TaskRunDao runDao;
    private DependencyDao dependencyDao;
    private NotificationDao notificationDao;
    private ExecutionService executionService;
    private User user;

    @Before
    public void setUp() {
        pool = new ThreadPoolManager();
        registry = new RunningTaskRegistry();
        taskDao = new JdbcTaskDao();
        runDao = new JdbcTaskRunDao();
        dependencyDao = new JdbcDependencyDao();
        notificationDao = new JdbcNotificationDao();
        executionService = new ExecutionServiceImpl(
                taskDao, runDao, dependencyDao, new NotifyServiceImpl(), pool, registry);
        user = insertUser("exec_user", Role.DEVELOPER);
    }

    @After
    public void tearDown() {
        pool.shutdownNow();
    }

    private Task insertBuiltin(String name, String params, int retryLimit, int retryInterval,
                               int timeoutSec, int alertAfter, int alertSilence) {
        Task task = newTask(user.getId(), name, TriggerMode.SCHEDULE, true, now());
        task.setTaskType(TaskType.BUILTIN);
        task.setParams(params);
        task.setRetryLimit(retryLimit);
        task.setRetryIntervalSec(retryInterval);
        task.setRetryBackoff(false);
        task.setTimeoutSec(timeoutSec);
        task.setAlertAfterFails(alertAfter);
        task.setAlertSilenceSec(alertSilence);
        task.setScheduleType(ScheduleType.FIXED_RATE);
        task.setScheduleExpr("3600");
        taskDao.insert(task);
        return task;
    }

    private static void waitUntil(String description, long timeoutMs, BooleanSupplier condition)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(50);
        }
        fail("等待超时: " + description);
    }

    private void waitLatestTerminal(long taskId, RunStatus expected, long timeoutMs)
            throws InterruptedException {
        waitUntil("任务#" + taskId + " 终态为 " + expected, timeoutMs, () -> {
            List<TaskRun> runs = runDao.findRecentByTaskId(taskId, 5);
            return !registry.contains(taskId)
                    && !runs.isEmpty()
                    && runs.get(0).getStatus() == expected;
        });
    }

    @Test
    public void test_success_recordsOutputAndResetsFails() throws Exception {
        Task task = insertBuiltin("成功任务", "PRINT:hello", 0, 1, 5, 1, 300);

        TaskRun triggered = executionService.trigger(task.getId(), TriggerSource.MANUAL);
        assertTrue(triggered.getId() > 0);

        waitLatestTerminal(task.getId(), RunStatus.SUCCESS, 5000);
        TaskRun run = runDao.findRecentByTaskId(task.getId(), 1).get(0);
        assertEquals(RunStatus.SUCCESS, run.getStatus());
        assertEquals("hello", run.getOutput());
        assertEquals(Integer.valueOf(0), run.getExitCode());
        assertNotNull(run.getDurationMs());
        assertNotNull(run.getEndTime());
        assertEquals(0, taskDao.findById(task.getId()).getConsecutiveFails());
    }

    @Test
    public void test_failureWithRetry2_createsThreeAttemptsAndOneNotification() throws Exception {
        Task task = insertBuiltin("重试任务", "FAIL:boom", 2, 1, 5, 1, 300);

        executionService.trigger(task.getId(), TriggerSource.MANUAL);

        waitUntil("任务重试 3 次后最终失败", 15000, () -> {
            List<TaskRun> runs = runDao.findRecentByTaskId(task.getId(), 10);
            return !registry.contains(task.getId())
                    && runs.size() == 3
                    && runs.get(0).getAttemptNo() == 3
                    && runs.get(0).getStatus() == RunStatus.FAILED;
        });

        List<TaskRun> runs = runDao.findRecentByTaskId(task.getId(), 10);
        assertEquals(3, runs.size());
        assertEquals(3, runs.get(0).getAttemptNo());
        assertEquals(2, runs.get(1).getAttemptNo());
        assertEquals(1, runs.get(2).getAttemptNo());
        for (TaskRun run : runs) {
            assertEquals(RunStatus.FAILED, run.getStatus());
            assertEquals("boom", run.getErrorMsg());
        }
        assertEquals(1, taskDao.findById(task.getId()).getConsecutiveFails());

        List<Notification> notifications = notificationDao.findRecentByUserId(user.getId(), 10);
        assertEquals("最终失败只发一次通知", 1, notifications.size());
        Notification notification = notifications.get(0);
        assertEquals("DB", notification.getChannel());
        assertEquals(task.getId(), notification.getTaskId());
        assertEquals(runs.get(0).getId(), notification.getRunId().longValue());
        assertTrue(notification.getContent().contains("重试任务"));
        assertTrue(notification.getContent().contains("尝试次数=3"));
        assertTrue(notification.getContent().contains("FAILED"));
    }

    @Test
    public void test_timeout_marksTimeoutAndInterruptsSleep() throws Exception {
        Task task = insertBuiltin("超时任务", "SLEEP:5000", 0, 1, 1, 1, 300);

        executionService.trigger(task.getId(), TriggerSource.MANUAL);

        waitLatestTerminal(task.getId(), RunStatus.TIMEOUT, 8000);
        TaskRun run = runDao.findRecentByTaskId(task.getId(), 1).get(0);
        assertEquals(RunStatus.TIMEOUT, run.getStatus());
        assertNotNull(run.getErrorMsg());
        assertTrue("错误信息应说明超时: " + run.getErrorMsg(), run.getErrorMsg().contains("超时"));
        assertNotNull(run.getDurationMs());
        assertTrue("超时任务耗时应接近 1 秒，实际 " + run.getDurationMs(), run.getDurationMs() >= 500);
        assertEquals(1, taskDao.findById(task.getId()).getConsecutiveFails());
    }

    @Test
    public void test_alertThresholdAndSilence_suppressesRepeatedNotifications() throws Exception {
        Task task = insertBuiltin("告警任务", "FAIL:x", 0, 1, 5, 2, 60);

        // 第 1 次失败：未达阈值 2，不通知
        executionService.trigger(task.getId(), TriggerSource.MANUAL);
        waitUntil("第 1 次失败后连续失败=1", 5000, () -> {
            Task t = taskDao.findById(task.getId());
            List<TaskRun> runs = runDao.findRecentByTaskId(task.getId(), 1);
            return !registry.contains(task.getId()) && t.getConsecutiveFails() == 1
                    && !runs.isEmpty() && runs.get(0).getStatus() == RunStatus.FAILED;
        });
        assertEquals(0, notificationDao.findRecentByUserId(user.getId(), 10).size());
        assertNull(taskDao.findById(task.getId()).getLastAlertTime());

        // 第 2 次失败：达到阈值 2，发送一次通知并记录 last_alert_time
        executionService.trigger(task.getId(), TriggerSource.MANUAL);
        waitUntil("第 2 次失败后发送通知", 5000, () -> {
            Task t = taskDao.findById(task.getId());
            List<TaskRun> runs = runDao.findRecentByTaskId(task.getId(), 1);
            return !registry.contains(task.getId()) && t.getConsecutiveFails() == 2
                    && !runs.isEmpty() && runs.get(0).getStatus() == RunStatus.FAILED;
        });
        assertEquals(1, notificationDao.findRecentByUserId(user.getId(), 10).size());
        assertNotNull(taskDao.findById(task.getId()).getLastAlertTime());

        // 第 3 次失败：仍在 60 秒静默期内，不再通知
        executionService.trigger(task.getId(), TriggerSource.MANUAL);
        waitUntil("第 3 次失败后静默", 5000, () -> {
            Task t = taskDao.findById(task.getId());
            List<TaskRun> runs = runDao.findRecentByTaskId(task.getId(), 1);
            return !registry.contains(task.getId()) && t.getConsecutiveFails() == 3
                    && !runs.isEmpty() && runs.get(0).getStatus() == RunStatus.FAILED;
        });
        assertEquals("静默期内不得重复通知", 1, notificationDao.findRecentByUserId(user.getId(), 10).size());
    }

    @Test
    public void test_triggerWhileRunning_writesSkippedRecord() throws Exception {
        Task task = insertBuiltin("防重任务", "SLEEP:600", 0, 1, 5, 1, 300);

        TaskRun first = executionService.trigger(task.getId(), TriggerSource.MANUAL);
        assertEquals(RunStatus.RUNNING, first.getStatus());

        TaskRun second = executionService.trigger(task.getId(), TriggerSource.SCHEDULE);
        assertEquals(RunStatus.SKIPPED, second.getStatus());
        assertEquals(SkipReason.ALREADY_RUNNING, second.getSkipReason());
        assertNull(second.getStartTime());

        waitUntil("任务执行成功", 5000, () -> {
            List<TaskRun> runs = runDao.findRecentByTaskId(task.getId(), 10);
            return !registry.contains(task.getId())
                    && runs.stream().anyMatch(r -> r.getStatus() == RunStatus.SUCCESS);
        });
        List<TaskRun> runs = runDao.findRecentByTaskId(task.getId(), 10);
        assertEquals(2, runs.size());
        long skippedCount = runs.stream().filter(r -> r.getStatus() == RunStatus.SKIPPED).count();
        assertEquals(1, skippedCount);
    }

    @Test
    public void test_success_triggersDependentTask() throws Exception {
        Task prereq = insertBuiltin("前置任务", "PRINT:ok", 0, 1, 5, 1, 300);

        Task dependent = newTask(user.getId(), "依赖任务", TriggerMode.DEPENDENT, true, null);
        dependent.setTaskType(TaskType.BUILTIN);
        dependent.setParams("PRINT:dep");
        dependent.setRetryLimit(0);
        dependent.setTimeoutSec(5);
        taskDao.insert(dependent);
        dependencyDao.insert(dependent.getId(), prereq.getId());

        executionService.trigger(prereq.getId(), TriggerSource.MANUAL);

        waitUntil("前置成功后自动触发依赖任务", 8000, () -> {
            List<TaskRun> depRuns = runDao.findRecentByTaskId(dependent.getId(), 5);
            return !depRuns.isEmpty()
                    && depRuns.get(0).getStatus() == RunStatus.SUCCESS
                    && depRuns.get(0).getTriggerSource() == TriggerSource.DEPENDENCY
                    && !registry.contains(dependent.getId());
        });
        TaskRun depRun = runDao.findRecentByTaskId(dependent.getId(), 1).get(0);
        assertEquals("dep", depRun.getOutput());
        assertEquals(TriggerSource.DEPENDENCY, depRun.getTriggerSource());
    }
}
