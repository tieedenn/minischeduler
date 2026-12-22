package com.minischeduler.executor;

import com.minischeduler.model.Task;

import java.util.Objects;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 一次任务尝试的执行上下文，随任务一起交给执行器。
 *
 * <p>持有当前 Task、runId、attemptNo、超时标记、当前 worker 的 Future 和子进程引用。
 * 超时控制线程到点后调用 {@link #cancel()}：置超时标记、取消 Future 并强制销毁子进程。
 */
public class TaskContext {

    private final Task task;
    private final long runId;
    private final int attemptNo;

    /** 超时标记：执行服务据此把本次尝试记为 TIMEOUT，而不是 FAILED。 */
    private final AtomicBoolean timedOut = new AtomicBoolean(false);

    /** 当前 worker 的 Future，cancel() 时用于中断执行线程。 */
    private final AtomicReference<Future<?>> future = new AtomicReference<>();

    /** 当前子进程引用（SHELL 任务），cancel() 时用于 destroyForcibly。 */
    private final AtomicReference<Process> process = new AtomicReference<>();

    public TaskContext(Task task, long runId, int attemptNo) {
        this.task = Objects.requireNonNull(task, "task");
        this.runId = runId;
        this.attemptNo = attemptNo;
    }

    /**
     * 超时取消：置超时标记 → 取消 Future（中断 worker 线程）→ 强制销毁子进程。
     * 可重复调用，幂等。
     */
    public void cancel() {
        timedOut.set(true);
        Future<?> f = future.get();
        if (f != null) {
            f.cancel(true);
        }
        Process p = process.get();
        if (p != null && p.isAlive()) {
            p.destroyForcibly();
        }
    }

    public Task getTask() {
        return task;
    }

    public long getRunId() {
        return runId;
    }

    public int getAttemptNo() {
        return attemptNo;
    }

    public boolean isTimedOut() {
        return timedOut.get();
    }

    public void setFuture(Future<?> future) {
        this.future.set(future);
    }

    public Future<?> getFuture() {
        return future.get();
    }

    public void setProcess(Process process) {
        this.process.set(process);
    }

    public Process getProcess() {
        return process.get();
    }

    /** 进程正常结束后清理引用，避免 cancel() 再去销毁一个已结束的进程。 */
    public void clearProcess(Process expected) {
        process.compareAndSet(expected, null);
    }
}
