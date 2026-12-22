package com.minischeduler.executor;

import com.minischeduler.exception.BizException;
import com.minischeduler.model.RunStatus;
import com.minischeduler.model.Task;
import com.minischeduler.model.TaskType;
import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * UT10：执行器体系单元测试（不连数据库）。
 */
public class ExecutorTest {

    private static Task builtin(String params) {
        Task task = new Task();
        task.setTaskType(TaskType.BUILTIN);
        task.setParams(params);
        return task;
    }

    private static TaskContext ctx(Task task) {
        return new TaskContext(task, 1L, 1);
    }

    @Test
    public void test_print_returnsSuccessWithText() throws Exception {
        ExecResult result = ExecutorFactory.of(TaskType.BUILTIN).execute(ctx(builtin("PRINT:hello")));

        assertEquals(RunStatus.SUCCESS, result.getStatus());
        assertEquals("hello", result.getOutput());
        assertEquals(Integer.valueOf(0), result.getExitCode());
        assertTrue(result.getDurationMs() >= 0);
    }

    @Test
    public void test_fail_returnsFailedWithExitCode1() throws Exception {
        ExecResult result = ExecutorFactory.of(TaskType.BUILTIN).execute(ctx(builtin("FAIL:boom")));

        assertEquals(RunStatus.FAILED, result.getStatus());
        assertEquals("boom", result.getErrorMsg());
        assertEquals(Integer.valueOf(1), result.getExitCode());
    }

    @Test
    public void test_sleep_completesSuccessfully() throws Exception {
        long start = System.currentTimeMillis();
        ExecResult result = ExecutorFactory.of(TaskType.BUILTIN).execute(ctx(builtin("SLEEP:50")));
        long elapsed = System.currentTimeMillis() - start;

        assertEquals(RunStatus.SUCCESS, result.getStatus());
        assertEquals(Integer.valueOf(0), result.getExitCode());
        assertTrue("SLEEP:50 应至少休眠约 50ms，实际 " + elapsed, elapsed >= 40);
    }

    @Test
    public void test_outputLongerThan2000_truncated() throws Exception {
        String longText = "a".repeat(2500);
        ExecResult result = ExecutorFactory.of(TaskType.BUILTIN).execute(ctx(builtin("PRINT:" + longText)));

        assertEquals(RunStatus.SUCCESS, result.getStatus());
        assertNotNull(result.getOutput());
        assertEquals(2000, result.getOutput().length());
    }

    @Test
    public void test_unknownAction_returnsFailedInsteadOfThrowing() throws Exception {
        ExecResult result = ExecutorFactory.of(TaskType.BUILTIN).execute(ctx(builtin("BOGUS:x")));

        assertEquals(RunStatus.FAILED, result.getStatus());
        assertTrue(result.getErrorMsg().contains("执行异常"));
    }

    @Test
    public void test_timeoutCancel_marksTimedOutAndInterruptsSleep() throws Exception {
        TaskContext context = ctx(builtin("SLEEP:2000"));
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<ExecResult> resultRef = new AtomicReference<>();
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<?> future = pool.submit(() -> {
                try {
                    resultRef.set(ExecutorFactory.of(TaskType.BUILTIN).execute(context));
                } catch (Exception e) {
                    // execute 模板方法会兜底异常，这里理论上不会走到
                } finally {
                    done.countDown();
                }
            });
            context.setFuture(future);

            Thread.sleep(200);
            context.cancel();

            assertTrue("超时取消后 worker 应尽快结束", done.await(2, TimeUnit.SECONDS));
            assertTrue("超时标记应为 true", context.isTimedOut());
            assertNotNull(resultRef.get());
            assertNotEquals("被中断的尝试不能是 SUCCESS（执行服务据此记为 TIMEOUT）",
                    RunStatus.SUCCESS, resultRef.get().getStatus());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void test_factory_returnsSingletonsAndRejectsNull() {
        assertSame(ExecutorFactory.of(TaskType.SHELL), ExecutorFactory.of(TaskType.SHELL));
        assertSame(ExecutorFactory.of(TaskType.HTTP), ExecutorFactory.of(TaskType.HTTP));
        assertSame(ExecutorFactory.of(TaskType.BUILTIN), ExecutorFactory.of(TaskType.BUILTIN));
        assertTrue(ExecutorFactory.of(TaskType.BUILTIN) instanceof BuiltinTaskExecutor);
        assertTrue(ExecutorFactory.of(TaskType.SHELL) instanceof ShellTaskExecutor);
        assertTrue(ExecutorFactory.of(TaskType.HTTP) instanceof HttpTaskExecutor);

        BizException e = assertThrows(BizException.class, () -> ExecutorFactory.of(null));
        assertEquals(400, e.getCode());
    }
}
