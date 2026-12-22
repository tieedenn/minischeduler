package com.minischeduler.util;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 线程池统一管理器：按规格书 5.8 的线程模型创建与关闭全部线程池。
 *
 * <ul>
 *   <li>exec-high：core 2 / max 4，队列 10，AbortPolicy，只执行 HIGH 任务；</li>
 *   <li>exec-normal：core 4 / max 8，队列 50，AbortPolicy，NORMAL 与 LOW 共享；</li>
 *   <li>timeout：2 线程延迟队列，负责到点取消超时任务；</li>
 *   <li>scheduler：1 线程，周期执行调度 tick；</li>
 *   <li>client：固定 8 线程，每个客户端连接一个 ClientHandler。</li>
 * </ul>
 *
 * <p>所有线程通过自定义 ThreadFactory 命名（如 scheduler-1、exec-high-1、client-3），
 * 便于日志排查；线程均为守护线程，不阻止 JVM 退出。
 */
public class ThreadPoolManager {

    private static final int HIGH_CORE = 2;
    private static final int HIGH_MAX = 4;
    private static final int HIGH_QUEUE = 10;

    private static final int NORMAL_CORE = 4;
    private static final int NORMAL_MAX = 8;
    private static final int NORMAL_QUEUE = 50;

    private static final int TIMEOUT_POOL_SIZE = 2;
    private static final int CLIENT_POOL_SIZE = 8;

    private final ThreadPoolExecutor highPool;
    private final ThreadPoolExecutor normalPool;
    private final ScheduledExecutorService timeoutPool;
    private final ScheduledExecutorService scheduler;
    private final ExecutorService clientPool;

    private final AtomicBoolean closed = new AtomicBoolean(false);

    public ThreadPoolManager() {
        highPool = new ThreadPoolExecutor(
                HIGH_CORE, HIGH_MAX, 60L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(HIGH_QUEUE),
                namedThreadFactory("exec-high"),
                new ThreadPoolExecutor.AbortPolicy());

        normalPool = new ThreadPoolExecutor(
                NORMAL_CORE, NORMAL_MAX, 60L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(NORMAL_QUEUE),
                namedThreadFactory("exec-normal"),
                new ThreadPoolExecutor.AbortPolicy());

        ScheduledThreadPoolExecutor timeoutExecutor =
                new ScheduledThreadPoolExecutor(TIMEOUT_POOL_SIZE, namedThreadFactory("timeout"));
        timeoutExecutor.setRemoveOnCancelPolicy(true);   // 取消的超时任务及时移出延迟队列
        timeoutPool = timeoutExecutor;

        scheduler = Executors.newSingleThreadScheduledExecutor(namedThreadFactory("scheduler"));
        clientPool = Executors.newFixedThreadPool(CLIENT_POOL_SIZE, namedThreadFactory("client"));
    }

    /** 高优先级任务池（只执行 HIGH）。 */
    public ThreadPoolExecutor getHighPool() {
        return highPool;
    }

    /** 普通任务池（NORMAL 与 LOW 共享）。 */
    public ThreadPoolExecutor getNormalPool() {
        return normalPool;
    }

    /** 超时控制延迟池。 */
    public ScheduledExecutorService getTimeoutPool() {
        return timeoutPool;
    }

    /** 调度线程池（单线程）。 */
    public ScheduledExecutorService getScheduler() {
        return scheduler;
    }

    /** 客户端连接处理池（固定 8 线程）。 */
    public ExecutorService getClientPool() {
        return clientPool;
    }

    /** 是否已经进入关闭流程（执行服务据此判断线程被中断是否由停机引起）。 */
    public boolean isShutdown() {
        return closed.get();
    }

    /**
     * 优雅关闭全部线程池，可重复调用：
     * 停调度线程 → 关闭执行池并等待最多 10 秒（超时 shutdownNow）→ 停超时池 → 关闭客户端池。
     */
    public void shutdown() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        scheduler.shutdownNow();

        highPool.shutdown();
        normalPool.shutdown();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        awaitQuietly(highPool, deadline);
        awaitQuietly(normalPool, deadline);
        if (!highPool.isTerminated()) {
            highPool.shutdownNow();
        }
        if (!normalPool.isTerminated()) {
            normalPool.shutdownNow();
        }

        timeoutPool.shutdownNow();

        clientPool.shutdown();
        try {
            if (!clientPool.awaitTermination(5, TimeUnit.SECONDS)) {
                clientPool.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            clientPool.shutdownNow();
        }
    }

    /** 立即关闭全部线程池（异常退出或测试清理时使用）。 */
    public void shutdownNow() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        scheduler.shutdownNow();
        highPool.shutdownNow();
        normalPool.shutdownNow();
        timeoutPool.shutdownNow();
        clientPool.shutdownNow();
    }

    private static void awaitQuietly(ExecutorService pool, long deadlineNanos) {
        try {
            long remaining = deadlineNanos - System.nanoTime();
            if (remaining > 0) {
                pool.awaitTermination(remaining, TimeUnit.NANOSECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static ThreadFactory namedThreadFactory(String prefix) {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + "-" + counter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }
}
