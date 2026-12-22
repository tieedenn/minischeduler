package com.minischeduler.util;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 运行中任务登记表：记录“当前正在执行”的任务 id。
 *
 * <p>ExecutionService 用它保证同一任务同一时刻最多一个执行实例（并发不变量①）；
 * TaskService 用它判断任务是否正在执行，从而拒绝修改调度字段或删除正在执行的任务。
 * 服务端启动时创建唯一实例并同时注入两个 Service，保证两边看到的是同一份状态。
 */
public class RunningTaskRegistry {

    private final Set<Long> runningIds = ConcurrentHashMap.newKeySet();

    /**
     * 尝试登记任务为运行中。
     *
     * @return true 表示登记成功（之前未在运行）；false 表示任务已在运行
     */
    public boolean tryAcquire(long taskId) {
        return runningIds.add(taskId);
    }

    /** 释放任务，允许下一次触发。 */
    public void release(long taskId) {
        runningIds.remove(taskId);
    }

    /** 任务当前是否在运行中。 */
    public boolean contains(long taskId) {
        return runningIds.contains(taskId);
    }
}
