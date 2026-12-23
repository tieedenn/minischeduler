package com.minischeduler.service;

import com.minischeduler.service.impl.ExecutionServiceImpl;
import com.minischeduler.service.impl.NotifyServiceImpl;
import com.minischeduler.service.impl.SchedulerServiceImpl;
import com.minischeduler.dao.BaseJdbcTest;
import com.minischeduler.dao.DependencyDao;
import com.minischeduler.dao.TaskDao;
import com.minischeduler.dao.TaskRunDao;
import com.minischeduler.dao.jdbc.JdbcDependencyDao;
import com.minischeduler.dao.jdbc.JdbcTaskDao;
import com.minischeduler.dao.jdbc.JdbcTaskRunDao;
import com.minischeduler.model.Role;
import com.minischeduler.model.RunStatus;
import com.minischeduler.model.ScheduleType;
import com.minischeduler.model.Task;
import com.minischeduler.model.TaskRun;
import com.minischeduler.model.TaskType;
import com.minischeduler.model.TriggerMode;
import com.minischeduler.model.User;
import com.minischeduler.util.RunningTaskRegistry;
import com.minischeduler.util.ThreadPoolManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * IT09：SchedulerService 集成测试（连接 minischeduler_test）。
 */
public class SchedulerServiceTest extends BaseJdbcTest {

    private ThreadPoolManager pool;
    private RunningTaskRegistry registry;
    private TaskDao taskDao;
    private TaskRunDao runDao;
    private SchedulerService schedulerService;
    private User user;

    @Before
    public void setUp() {
        pool = new ThreadPoolManager();
        registry = new RunningTaskRegistry();
        taskDao = new JdbcTaskDao();
        runDao = new JdbcTaskRunDao();
        DependencyDao dependencyDao = new JdbcDependencyDao();
        ExecutionService executionService = new ExecutionServiceImpl(
                taskDao, runDao, dependencyDao, new NotifyServiceImpl(), pool, registry);
        schedulerService = new SchedulerServiceImpl(taskDao, executionService, pool);
        user = insertUser("sched_user", Role.DEVELOPER);
    }

    @After
    public void tearDown() {
        schedulerService.shutdown();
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

    @Test
    public void test_fixedRateTask_runsAndStopsAfterDisable() throws Exception {
        Task task = newTask(user.getId(), "每秒任务", TriggerMode.SCHEDULE, true, now());
        task.setTaskType(TaskType.BUILTIN);
        task.setParams("PRINT:tick");
        task.setScheduleType(ScheduleType.FIXED_RATE);
        task.setScheduleExpr("1");
        task.setTimeoutSec(5);
        task.setRetryLimit(0);
        taskDao.insert(task);

        schedulerService.start();

        waitUntil("固定间隔 1 秒任务至少执行 2 次", 6000, () -> {
            List<TaskRun> runs = runDao.findRecentByTaskId(task.getId(), 20);
            return runs.size() >= 2;
        });
        List<TaskRun> runs = runDao.findRecentByTaskId(task.getId(), 20);
        assertTrue(runs.size() >= 2);
        for (TaskRun run : runs) {
            assertEquals(RunStatus.SUCCESS, run.getStatus());
            assertEquals("tick", run.getOutput());
        }

        // 停用后不再新增执行记录
        Task current = taskDao.findById(task.getId());
        current.setEnabled(false);
        current.setNextRunTime(null);
        taskDao.update(current);
        Thread.sleep(200);      // 等待可能正在进行的 tick 收尾
        int countAfterDisable = runDao.findRecentByTaskId(task.getId(), 100).size();
        Thread.sleep(1500);
        assertEquals("停用后不应再触发任务",
                countAfterDisable, runDao.findRecentByTaskId(task.getId(), 100).size());
    }

    @Test
    public void test_recover_recomputesFixedRateAndDisablesExpiredOnce() {
        Task fixed = newTask(user.getId(), "待恢复固定任务", TriggerMode.SCHEDULE, true, null);
        fixed.setTaskType(TaskType.BUILTIN);
        fixed.setParams("PRINT:x");
        fixed.setScheduleType(ScheduleType.FIXED_RATE);
        fixed.setScheduleExpr("60");
        taskDao.insert(fixed);

        Task once = newTask(user.getId(), "过期一次性", TriggerMode.SCHEDULE, true, null);
        once.setTaskType(TaskType.BUILTIN);
        once.setParams("PRINT:x");
        once.setScheduleType(ScheduleType.ONCE);
        once.setScheduleExpr(LocalDateTime.now().minusMinutes(5).withNano(0)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        taskDao.insert(once);

        schedulerService.recover();

        Task recovered = taskDao.findById(fixed.getId());
        assertTrue(recovered.isEnabled());
        assertNotNull(recovered.getNextRunTime());
        assertTrue(recovered.getNextRunTime().isAfter(now()));

        Task expired = taskDao.findById(once.getId());
        assertFalse("过期的 ONCE 任务应被自动停用", expired.isEnabled());
        assertNull(expired.getNextRunTime());
    }
}
