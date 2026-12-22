package com.minischeduler.executor;

import com.minischeduler.model.TaskType;

/**
 * 任务执行器接口：每种任务类型（SHELL / HTTP / BUILTIN）各有一个实现。
 *
 * <p>执行器只负责“执行一次尝试并返回结果”，不读写数据库、不处理重试和超时；
 * 重试、超时判定、记录落库由 ExecutionService 统一协调。
 */
public interface TaskExecutor {

    /** 该执行器负责的任务类型。 */
    TaskType type();

    /**
     * 执行一次尝试。
     *
     * @param ctx 执行上下文（任务、runId、attemptNo、超时标记、子进程引用）
     * @return 本次尝试的结果
     * @throws Exception 执行过程中的异常（具体实现通常由 AbstractTaskExecutor 统一兜底）
     */
    ExecResult execute(TaskContext ctx) throws Exception;
}
