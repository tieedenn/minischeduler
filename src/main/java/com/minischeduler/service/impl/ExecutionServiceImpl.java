package com.minischeduler.service.impl;

import com.minischeduler.service.ExecutionService;
import com.minischeduler.service.NotifyService;
import com.minischeduler.dao.DependencyDao;
import com.minischeduler.dao.TaskDao;
import com.minischeduler.dao.TaskRunDao;
import com.minischeduler.dao.jdbc.JdbcDependencyDao;
import com.minischeduler.dao.jdbc.JdbcTaskDao;
import com.minischeduler.dao.jdbc.JdbcTaskRunDao;
import com.minischeduler.exception.BizException;
import com.minischeduler.executor.ExecResult;
import com.minischeduler.executor.ExecutorFactory;
import com.minischeduler.executor.TaskContext;
import com.minischeduler.model.Priority;
import com.minischeduler.model.RunStatus;
import com.minischeduler.model.SkipReason;
import com.minischeduler.model.Task;
import com.minischeduler.model.TaskRun;
import com.minischeduler.model.TriggerMode;
import com.minischeduler.model.TriggerSource;
import com.minischeduler.model.User;
import com.minischeduler.util.DbUtil;
import com.minischeduler.util.ExponentialBackoffPolicy;
import com.minischeduler.util.FixedRetryPolicy;
import com.minischeduler.util.RetryPolicy;
import com.minischeduler.util.RunningTaskRegistry;
import com.minischeduler.util.ThreadPoolManager;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 任务执行服务实现（F04 / F05 / F07）：统一触发入口、并发防重、超时中断、失败重试、
 * 告警阈值与静默期判定、成功后触发下游依赖任务。
 *
 * <p>线程模型：trigger 负责同步插入 RUNNING 记录并把一次“尝试”作为 FutureTask 提交到
 * exec-high 或 exec-normal 线程池后立即返回；尝试线程执行完成后更新终态，
 * 需要重试时等待退避间隔后插入下一条 RUNNING 记录并提交下一次尝试。
 */
public class ExecutionServiceImpl implements ExecutionService {

    private static final int MAX_OUTPUT_LENGTH = 2000;
    private static final int MAX_ERROR_LENGTH = 500;

    private final TaskDao taskDao;
    private final TaskRunDao taskRunDao;
    private final DependencyDao dependencyDao;
    private final NotifyService notifyService;
    private final ThreadPoolManager poolManager;
    private final RunningTaskRegistry runningTasks;

    public ExecutionServiceImpl() {
        this(new JdbcTaskDao(), new JdbcTaskRunDao(), new JdbcDependencyDao(),
                new NotifyServiceImpl(), new ThreadPoolManager(), new RunningTaskRegistry());
    }

    public ExecutionServiceImpl(TaskDao taskDao, TaskRunDao taskRunDao, DependencyDao dependencyDao,
                                NotifyService notifyService, ThreadPoolManager poolManager,
                                RunningTaskRegistry runningTasks) {
        this.taskDao = Objects.requireNonNull(taskDao, "taskDao");
        this.taskRunDao = Objects.requireNonNull(taskRunDao, "taskRunDao");
        this.dependencyDao = Objects.requireNonNull(dependencyDao, "dependencyDao");
        this.notifyService = Objects.requireNonNull(notifyService, "notifyService");
        this.poolManager = Objects.requireNonNull(poolManager, "poolManager");
        this.runningTasks = Objects.requireNonNull(runningTasks, "runningTasks");
    }

    @Override
    public TaskRun trigger(long taskId, TriggerSource source) {
        if (source == null) {
            throw new BizException(400, "触发来源不能为空");
        }
        Task task = taskDao.findById(taskId);
        if (task == null) {
            throw new BizException(404, "任务不存在: " + taskId);
        }

        // 并发不变量①：同一任务同一时刻最多一个执行实例
        if (!runningTasks.tryAcquire(taskId)) {
            TaskRun skipped = new TaskRun();
            skipped.setTaskId(taskId);
            skipped.setTriggerSource(source);
            skipped.setStatus(RunStatus.SKIPPED);
            skipped.setAttemptNo(1);
            skipped.setSkipReason(SkipReason.ALREADY_RUNNING);
            skipped.setStartTime(null);
            skipped.setEndTime(now());
            skipped.setDurationMs(0);
            taskRunDao.insert(skipped);
            return skipped;
        }

        TaskRun run = new TaskRun();
        run.setTaskId(taskId);
        run.setTriggerSource(source);
        run.setStatus(RunStatus.RUNNING);
        run.setAttemptNo(1);
        run.setStartTime(now());
        try {
            taskRunDao.insert(run);
        } catch (RuntimeException e) {
            runningTasks.release(taskId);
            throw e;
        }
        submitAttempt(task, run);
        return run;
    }

    @Override
    public TaskRun manualTrigger(User operator, long taskId) {
        requireOperator(operator);
        Task task = taskDao.findById(taskId);
        if (task == null) {
            throw new BizException(404, "任务不存在: " + taskId);
        }
        if (!operator.canManageTask(task)) {
            throw new BizException(403, "无权操作该任务: " + taskId);
        }
        if (runningTasks.contains(taskId)) {
            throw new BizException(409, "任务正在执行中: " + taskId);
        }
        if (!task.isEnabled()) {
            throw new BizException(422, "任务已停用，无法手动触发: " + taskId);
        }
        TaskRun run = trigger(taskId, TriggerSource.MANUAL);
        if (run.getStatus() == RunStatus.SKIPPED) {
            // 极小概率并发窗口：检查后到 trigger 之间被其他线程抢先执行
            throw new BizException(409, "任务正在执行中: " + taskId);
        }
        return run;
    }

    @Override
    public List<TaskRun> listRuns(User operator, long taskId, int limit) {
        requireOperator(operator);
        if (limit < 1 || limit > 100) {
            throw new BizException(400, "limit 必须在 1~100 之间，当前值: " + limit);
        }
        Task task = taskDao.findById(taskId);
        if (task == null) {
            throw new BizException(404, "任务不存在: " + taskId);
        }
        if (!operator.canManageTask(task)) {
            throw new BizException(403, "无权查看该任务的执行记录: " + taskId);
        }
        return taskRunDao.findRecentByTaskId(taskId, limit);
    }

    @Override
    public TaskRun getRun(User operator, long runId) {
        requireOperator(operator);
        TaskRun run = taskRunDao.findById(runId);
        if (run == null) {
            throw new BizException(404, "执行记录不存在: " + runId);
        }
        Task task = taskDao.findById(run.getTaskId());
        if (task == null) {
            throw new BizException(404, "执行记录所属任务不存在: " + run.getTaskId());
        }
        if (!operator.canManageTask(task)) {
            throw new BizException(403, "无权查看该执行记录: " + runId);
        }
        return run;
    }

    /* ===================== 执行与重试 ===================== */

    /** 把一次尝试提交到对应优先级线程池；队列满时写 REJECTED 记录并释放运行标记。 */
    private void submitAttempt(Task task, TaskRun run) {
        TaskContext ctx = new TaskContext(task, run.getId(), run.getAttemptNo());
        FutureTask<Void> future = new FutureTask<>(() -> {
            runAttempt(task, run, ctx);
            return null;
        });
        ctx.setFuture(future);

        ExecutorService pool = task.getPriority() == Priority.HIGH
                ? poolManager.getHighPool()
                : poolManager.getNormalPool();
        try {
            pool.execute(future);
        } catch (RejectedExecutionException e) {
            markRejected(task, run);
            runningTasks.release(task.getId());
        }
    }

    /** 一次尝试的完整流程：注册超时任务 → 执行 → 判定终态 → 重试或收尾。 */
    private void runAttempt(Task task, TaskRun run, TaskContext ctx) {
        boolean handoffToNextAttempt = false;
        try {
            ScheduledFuture<?> timeoutFuture = poolManager.getTimeoutPool()
                    .schedule(ctx::cancel, Math.max(1, task.getTimeoutSec()), TimeUnit.SECONDS);
            ExecResult result;
            try {
                result = ExecutorFactory.of(task.getTaskType()).execute(ctx);
            } catch (Exception e) {
                result = ExecResult.failed("执行异常: " + e.getMessage());
            } finally {
                timeoutFuture.cancel(false);
            }

            boolean timedOut = ctx.isTimedOut();
            if (!timedOut && poolManager.isShutdown()) {
                // 停机中断：按规格不新增状态，记录保持 RUNNING
                return;
            }

            RunStatus status = timedOut
                    ? RunStatus.TIMEOUT
                    : (result.isSuccess() ? RunStatus.SUCCESS : RunStatus.FAILED);
            run.setStatus(status);
            run.setEndTime(now());
            run.setDurationMs((int) Math.min(Integer.MAX_VALUE, Math.max(0, result.getDurationMs())));
            run.setExitCode(result.getExitCode());
            run.setOutput(truncate(result.getOutput(), MAX_OUTPUT_LENGTH));
            String errorMsg = timedOut
                    ? "任务执行超时（超过 " + task.getTimeoutSec() + " 秒）"
                    : result.getErrorMsg();
            run.setErrorMsg(truncate(errorMsg, MAX_ERROR_LENGTH));

            boolean success = status == RunStatus.SUCCESS;
            boolean canRetry = !success && run.getAttemptNo() <= task.getRetryLimit();
            if (canRetry) {
                // 非最终尝试：只更新本条记录，不改变连续失败计数
                DbUtil.inTransaction(() -> {
                    taskRunDao.update(run);
                    return null;
                });
                int delaySeconds = retryPolicy(task).delaySeconds(run.getAttemptNo());
                try {
                    Thread.sleep(delaySeconds * 1000L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;     // 停机中断：不再发起下一次尝试
                }
                TaskRun next = new TaskRun();
                next.setTaskId(task.getId());
                next.setTriggerSource(run.getTriggerSource());
                next.setStatus(RunStatus.RUNNING);
                next.setAttemptNo(run.getAttemptNo() + 1);
                next.setStartTime(now());
                taskRunDao.insert(next);
                handoffToNextAttempt = true;
                submitAttempt(task, next);
            } else {
                finishFinalAttempt(task, run, success);
            }
        } catch (RuntimeException e) {
            System.err.println("[执行] 任务#" + task.getId() + " 尝试处理异常: " + e.getMessage());
        } finally {
            if (!handoffToNextAttempt) {
                runningTasks.release(task.getId());
            }
        }
    }

    /**
     * 最终尝试收尾：同一事务更新执行记录与任务运行状态（连续失败次数、最近告警时间），
     * 事务提交后按规则发送告警；成功时评估并触发下游依赖任务。
     */
    private void finishFinalAttempt(Task task, TaskRun run, boolean success) {
        int newFails;
        LocalDateTime lastAlert = task.getLastAlertTime();
        boolean shouldNotify = false;
        if (success) {
            newFails = 0;
        } else {
            newFails = task.getConsecutiveFails() + 1;
            LocalDateTime now = now();
            boolean reached = newFails >= task.getAlertAfterFails();
            boolean silent = lastAlert != null
                    && Duration.between(lastAlert, now).getSeconds() < task.getAlertSilenceSec();
            if (reached && !silent) {
                shouldNotify = true;
                lastAlert = now;
            }
        }

        final int finalFails = newFails;
        final LocalDateTime finalLastAlert = lastAlert;
        DbUtil.inTransaction(() -> {
            taskRunDao.update(run);
            taskDao.updateRuntimeState(task.getId(), finalFails, finalLastAlert);
            return null;
        });
        task.setConsecutiveFails(finalFails);
        task.setLastAlertTime(finalLastAlert);

        if (shouldNotify) {
            try {
                notifyService.sendFailure(task, run);
            } catch (RuntimeException e) {
                System.err.println("[执行] 发送失败通知异常，任务#" + task.getId() + ": " + e.getMessage());
            }
        }
        if (success) {
            evaluateDependents(task);
        }
    }

    /** 成功执行后：若某直接下游已启用且其全部前置的最近有效执行都是 SUCCESS，则触发该下游。 */
    private void evaluateDependents(Task task) {
        List<Long> dependentIds = dependencyDao.findDependentIds(task.getId());
        for (Long dependentId : dependentIds) {
            try {
                Task dependent = taskDao.findById(dependentId);
                if (dependent == null || !dependent.isEnabled()
                        || dependent.getTriggerMode() != TriggerMode.DEPENDENT) {
                    continue;
                }
                boolean allOk = true;
                for (Long prereqId : dependencyDao.findPrereqIds(dependentId)) {
                    TaskRun latest = taskRunDao.findLatestValidByTaskId(prereqId);
                    if (latest == null || latest.getStatus() != RunStatus.SUCCESS) {
                        allOk = false;
                        break;
                    }
                }
                if (allOk) {
                    trigger(dependentId, TriggerSource.DEPENDENCY);
                }
            } catch (RuntimeException e) {
                // 单个下游触发失败只记日志，不影响其他下游
                System.err.println("[执行] 触发下游任务#" + dependentId + " 失败: " + e.getMessage());
            }
        }
    }

    /** 写入 REJECTED 终态记录（队列已满，无法执行）。 */
    private void markRejected(Task task, TaskRun run) {
        run.setStatus(RunStatus.REJECTED);
        run.setEndTime(now());
        run.setDurationMs(0);
        run.setErrorMsg("执行队列已满");
        try {
            taskRunDao.update(run);
        } catch (RuntimeException e) {
            System.err.println("[执行] 写入 REJECTED 记录失败，任务#" + task.getId() + ": " + e.getMessage());
        }
    }

    private static RetryPolicy retryPolicy(Task task) {
        return task.isRetryBackoff()
                ? new ExponentialBackoffPolicy(task.getRetryIntervalSec())
                : new FixedRetryPolicy(task.getRetryIntervalSec());
    }

    private static void requireOperator(User operator) {
        if (operator == null) {
            throw new BizException(401, "未登录");
        }
    }

    private static String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max);
    }

    private static LocalDateTime now() {
        return LocalDateTime.now().withNano(0);
    }
}
