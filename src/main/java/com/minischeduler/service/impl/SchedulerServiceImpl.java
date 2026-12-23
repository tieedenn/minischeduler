package com.minischeduler.service.impl;

import com.minischeduler.service.ExecutionService;
import com.minischeduler.service.SchedulerService;
import com.minischeduler.dao.TaskDao;
import com.minischeduler.dao.jdbc.JdbcTaskDao;
import com.minischeduler.model.Task;
import com.minischeduler.model.TriggerMode;
import com.minischeduler.model.TriggerSource;
import com.minischeduler.schedule.Schedule;
import com.minischeduler.schedule.ScheduleFactory;
import com.minischeduler.util.ThreadPoolManager;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 调度服务实现（F03）：启动恢复、每秒扫描到期任务、推进 nextRunTime 并提交执行。
 *
 * <p>关键顺序：对每个到期任务先计算并写回下一次执行时间（ONCE 同时停用），
 * 再调用 ExecutionService.trigger，保证即使提交执行失败也不会在下一次 tick 重复触发同一任务。
 */
public class SchedulerServiceImpl implements SchedulerService {

    private static final long TICK_INTERVAL_MS = 1000L;

    private final TaskDao taskDao;
    private final ExecutionService executionService;
    private final ThreadPoolManager poolManager;
    private final AtomicBoolean started = new AtomicBoolean(false);

    private volatile ScheduledFuture<?> scheduledFuture;

    public SchedulerServiceImpl() {
        this(new JdbcTaskDao(), new ExecutionServiceImpl(), new ThreadPoolManager());
    }

    public SchedulerServiceImpl(ExecutionService executionService, ThreadPoolManager poolManager) {
        this(new JdbcTaskDao(), executionService, poolManager);
    }

    public SchedulerServiceImpl(TaskDao taskDao, ExecutionService executionService,
                                ThreadPoolManager poolManager) {
        this.taskDao = Objects.requireNonNull(taskDao, "taskDao");
        this.executionService = Objects.requireNonNull(executionService, "executionService");
        this.poolManager = Objects.requireNonNull(poolManager, "poolManager");
    }

    @Override
    public void recover() {
        LocalDateTime now = now();
        List<Task> tasks = taskDao.findAll();
        for (Task task : tasks) {
            if (!task.isEnabled() || task.getTriggerMode() != TriggerMode.SCHEDULE) {
                continue;
            }
            try {
                Schedule schedule = ScheduleFactory.from(task);
                LocalDateTime next = schedule.nextAfter(now);
                if (next == null) {
                    // ONCE 已过期或表达式无法再命中：自动停用，错过的执行不补跑
                    task.setEnabled(false);
                    task.setNextRunTime(null);
                    taskDao.update(task);
                } else {
                    taskDao.updateNextRunTime(task.getId(), next);
                }
            } catch (RuntimeException e) {
                System.err.println("[调度] 恢复任务#" + task.getId() + " 失败: " + e.getMessage());
            }
        }
    }

    @Override
    public void start() {
        if (!started.compareAndSet(false, true)) {
            return;
        }
        scheduledFuture = poolManager.getScheduler().scheduleAtFixedRate(
                this::safeTick, 0L, TICK_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    @Override
    public synchronized void tick() {
        LocalDateTime now = now();
        List<Task> dueTasks = taskDao.findDueTasks(now);
        for (Task task : dueTasks) {
            try {
                Schedule schedule = ScheduleFactory.from(task);
                LocalDateTime next = schedule.nextAfter(now);
                if (next == null) {
                    // ONCE 到期：先自动停用并清空下次时间，再提交执行
                    task.setEnabled(false);
                    task.setNextRunTime(null);
                    taskDao.update(task);
                } else {
                    taskDao.updateNextRunTime(task.getId(), next);
                }
                executionService.trigger(task.getId(), TriggerSource.SCHEDULE);
            } catch (RuntimeException e) {
                // 单个任务失败不得中断整个 tick
                System.err.println("[调度] 触发到期任务#" + task.getId() + " 失败: " + e.getMessage());
            }
        }
    }

    @Override
    public void shutdown() {
        started.set(false);
        ScheduledFuture<?> future = scheduledFuture;
        if (future != null) {
            future.cancel(false);
            scheduledFuture = null;
        }
        poolManager.shutdown();
    }

    /** 供定时线程调用：捕获所有异常，避免周期任务因一次异常被取消。 */
    private void safeTick() {
        try {
            tick();
        } catch (RuntimeException e) {
            System.err.println("[调度] tick 执行异常: " + e.getMessage());
        }
    }

    private static LocalDateTime now() {
        return LocalDateTime.now().withNano(0);
    }
}
