package com.minischeduler.dao;

import com.minischeduler.dao.jdbc.JdbcTaskDao;
import com.minischeduler.dao.jdbc.JdbcTaskRunDao;
import com.minischeduler.model.Role;
import com.minischeduler.model.RunStatus;
import com.minischeduler.model.SkipReason;
import com.minischeduler.model.Task;
import com.minischeduler.model.TaskRun;
import com.minischeduler.model.TriggerSource;
import com.minischeduler.model.User;
import org.junit.Before;
import org.junit.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * IT06：TaskRunDao 集成测试（对应 JdbcTaskRunDao，表 t_task_run）。
 */
public class TaskRunDaoTest extends BaseJdbcTest {

    private TaskRunDao runDao;
    private Task taskA;
    private Task taskB;

    @Before
    public void setUp() {
        runDao = new JdbcTaskRunDao();
        TaskDao taskDao = new JdbcTaskDao();
        User owner = insertUser("owner", Role.DEVELOPER);
        taskA = newTask(owner.getId(), "task_a");
        taskDao.insert(taskA);
        taskB = newTask(owner.getId(), "task_b");
        taskDao.insert(taskB);
    }

    /** 构造一条执行记录；SKIPPED 状态会自动补上 skipReason。 */
    private TaskRun newRun(long taskId, RunStatus status, int attemptNo) {
        TaskRun run = new TaskRun();
        run.setTaskId(taskId);
        run.setTriggerSource(TriggerSource.MANUAL);
        run.setStatus(status);
        run.setAttemptNo(attemptNo);
        if (status == RunStatus.SKIPPED) {
            run.setSkipReason(SkipReason.ALREADY_RUNNING);
        }
        return run;
    }

    /** 插入一条最简记录并返回（id 已回填）。 */
    private TaskRun insertRun(Task task, RunStatus status, int attemptNo) {
        TaskRun run = newRun(task.getId(), status, attemptNo);
        runDao.insert(run);
        return run;
    }

    @Test
    public void test_insertRunning_andFindById_nullableFieldsAreNull() {
        TaskRun run = newRun(taskA.getId(), RunStatus.RUNNING, 1);
        LocalDateTime start = now();
        run.setStartTime(start);

        long id = runDao.insert(run);
        assertTrue(id > 0);
        assertEquals(id, run.getId());

        TaskRun loaded = runDao.findById(id);
        assertNotNull(loaded);
        assertEquals(id, loaded.getId());
        assertEquals(taskA.getId(), loaded.getTaskId());
        assertEquals(TriggerSource.MANUAL, loaded.getTriggerSource());
        assertEquals(RunStatus.RUNNING, loaded.getStatus());
        assertEquals(1, loaded.getAttemptNo());
        assertEquals(start, loaded.getStartTime());
        assertNull(loaded.getSkipReason());
        assertNull(loaded.getEndTime());
        assertNull("未结束时 duration_ms 应为 NULL", loaded.getDurationMs());
        assertNull("未结束时 exit_code 应为 NULL", loaded.getExitCode());
        assertNull(loaded.getOutput());
        assertNull(loaded.getErrorMsg());
        assertNotNull(loaded.getCreatedAt());
    }

    @Test
    public void test_findById_notExists_returnsNull() {
        assertNull(runDao.findById(999999L));
    }

    @Test
    public void test_insertSkipped_withSkipReason() {
        TaskRun run = newRun(taskA.getId(), RunStatus.SKIPPED, 1);
        long id = runDao.insert(run);

        TaskRun loaded = runDao.findById(id);
        assertNotNull(loaded);
        assertEquals(RunStatus.SKIPPED, loaded.getStatus());
        assertEquals(SkipReason.ALREADY_RUNNING, loaded.getSkipReason());
        assertNull("跳过时没有开始时间", loaded.getStartTime());
        assertNull("跳过时没有结束时间", loaded.getEndTime());
    }

    @Test
    public void test_update_writesSuccessTerminalFields() {
        TaskRun run = newRun(taskA.getId(), RunStatus.RUNNING, 1);
        run.setStartTime(now());
        runDao.insert(run);

        LocalDateTime end = now();
        run.setStatus(RunStatus.SUCCESS);
        run.setEndTime(end);
        run.setDurationMs(1500);
        run.setExitCode(0);
        run.setOutput("done");
        run.setErrorMsg(null);
        runDao.update(run);

        TaskRun loaded = runDao.findById(run.getId());
        assertEquals(RunStatus.SUCCESS, loaded.getStatus());
        assertEquals(end, loaded.getEndTime());
        assertEquals(Integer.valueOf(1500), loaded.getDurationMs());
        assertEquals(Integer.valueOf(0), loaded.getExitCode());
        assertEquals("done", loaded.getOutput());
        assertNull(loaded.getErrorMsg());
        assertNull(loaded.getSkipReason());
    }

    @Test
    public void test_update_writesFailedTerminalFields() {
        TaskRun run = newRun(taskA.getId(), RunStatus.RUNNING, 1);
        run.setStartTime(now());
        runDao.insert(run);

        LocalDateTime end = now();
        run.setStatus(RunStatus.FAILED);
        run.setEndTime(end);
        run.setDurationMs(200);
        run.setExitCode(2);
        run.setOutput("");
        run.setErrorMsg("exit code 2");
        runDao.update(run);

        TaskRun loaded = runDao.findById(run.getId());
        assertEquals(RunStatus.FAILED, loaded.getStatus());
        assertEquals(end, loaded.getEndTime());
        assertEquals(Integer.valueOf(200), loaded.getDurationMs());
        assertEquals(Integer.valueOf(2), loaded.getExitCode());
        assertEquals("", loaded.getOutput());
        assertEquals("exit code 2", loaded.getErrorMsg());
    }

    @Test
    public void test_findRecentByTaskId_descOrderLimitAndIsolation() {
        TaskRun r1 = insertRun(taskA, RunStatus.SUCCESS, 1);
        TaskRun r2 = insertRun(taskA, RunStatus.FAILED, 2);
        TaskRun r3 = insertRun(taskA, RunStatus.SUCCESS, 3);
        insertRun(taskB, RunStatus.SUCCESS, 1);

        List<TaskRun> latestTwo = runDao.findRecentByTaskId(taskA.getId(), 2);
        assertEquals(2, latestTwo.size());
        assertEquals("按 id 倒序，最新的在最前", r3.getId(), latestTwo.get(0).getId());
        assertEquals(r2.getId(), latestTwo.get(1).getId());

        List<TaskRun> all = runDao.findRecentByTaskId(taskA.getId(), 10);
        assertEquals(3, all.size());
        assertEquals(r3.getId(), all.get(0).getId());
        assertEquals(r2.getId(), all.get(1).getId());
        assertEquals(r1.getId(), all.get(2).getId());
        for (TaskRun run : all) {
            assertEquals("不能查出其他任务的执行记录", taskA.getId(), run.getTaskId());
        }

        assertTrue(runDao.findRecentByTaskId(999999L, 10).isEmpty());
    }

    @Test
    public void test_findLatestValidByTaskId_skipsNonValidStatuses() {
        TaskRun success = insertRun(taskA, RunStatus.SUCCESS, 1);
        // 之后插入的 SKIPPED / REJECTED / RUNNING 都不是有效终态，应被忽略
        insertRun(taskA, RunStatus.SKIPPED, 1);
        insertRun(taskA, RunStatus.REJECTED, 2);
        insertRun(taskA, RunStatus.RUNNING, 3);

        TaskRun latest = runDao.findLatestValidByTaskId(taskA.getId());
        assertNotNull(latest);
        assertEquals(success.getId(), latest.getId());
        assertEquals(RunStatus.SUCCESS, latest.getStatus());

        // 再失败后，最新有效终态变成 FAILED
        TaskRun failed = insertRun(taskA, RunStatus.FAILED, 4);
        latest = runDao.findLatestValidByTaskId(taskA.getId());
        assertEquals(failed.getId(), latest.getId());
        assertEquals(RunStatus.FAILED, latest.getStatus());

        // TIMEOUT 同样属于有效终态
        TaskRun timeout = insertRun(taskA, RunStatus.TIMEOUT, 5);
        latest = runDao.findLatestValidByTaskId(taskA.getId());
        assertEquals(timeout.getId(), latest.getId());
        assertEquals(RunStatus.TIMEOUT, latest.getStatus());

        // 某任务只有 SKIPPED / REJECTED / RUNNING 时返回 null
        insertRun(taskB, RunStatus.SKIPPED, 1);
        insertRun(taskB, RunStatus.REJECTED, 2);
        insertRun(taskB, RunStatus.RUNNING, 3);
        TaskRun none = runDao.findLatestValidByTaskId(taskB.getId());
        assertNull(none);

        assertNull(runDao.findLatestValidByTaskId(999999L));
    }
}
