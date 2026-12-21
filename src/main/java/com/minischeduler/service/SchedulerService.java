package com.minischeduler.service;

/**
 * 调度服务：驱动“扫描到期任务 → 提交执行”的后台循环。
 */
public interface SchedulerService {

    /**
     * 启动恢复：服务端启动时调用，重新计算各 SCHEDULE 任务的 nextRunTime，
     * 并处理上次异常退出遗留的中间状态，保证调度可以继续。
     */
    void recover();

    /**
     * 启动后台调度线程，按固定周期（每秒）调用 {@link #tick()}。
     */
    void start();

    /**
     * 执行一次调度扫描：取出到期的 SCHEDULE 任务，提交执行并推进 nextRunTime。
     * 测试中可以直接调用本方法，不必等待后台线程。
     */
    void tick();

    /**
     * 停止后台调度线程并释放相关资源（服务端优雅停机时调用）。
     */
    void shutdown();
}
