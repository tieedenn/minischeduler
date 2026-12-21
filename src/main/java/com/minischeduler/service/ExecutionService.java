package com.minischeduler.service;

import com.minischeduler.model.TaskRun;
import com.minischeduler.model.TriggerSource;
import com.minischeduler.model.User;

import java.util.List;

/**
 * 任务执行服务：统一触发入口、手动触发权限校验、执行记录查询。
 */
public interface ExecutionService {

    /**
     * 触发一次任务执行的统一入口，调度线程、依赖触发、手动触发最终都走这里。
     *
     * <p>负责同任务防并发重入（正在执行时写入 SKIPPED + ALREADY_RUNNING 记录）、
     * 按优先级提交线程池、超时控制与失败重试；执行尝试的记录落库由本方法协调完成。
     *
     * @param taskId 任务 id
     * @param source 本次触发来源
     * @return 本次触发对应的执行记录（RUNNING 或 SKIPPED/REJECTED 等）
     */
    TaskRun trigger(long taskId, TriggerSource source);

    /**
     * 手动立即执行任务：先校验操作者对该任务有管理权限，再调用
     * {@link #trigger(long, TriggerSource)}，不改变任务原有的调度计划。
     *
     * @param operator 当前操作者
     * @param taskId   任务 id
     * @return 本次触发对应的执行记录
     */
    TaskRun manualTrigger(User operator, long taskId);

    /**
     * 查询某个任务最近的执行记录：先校验任务对该操作者可见，再按 id 倒序返回最多 limit 条。
     *
     * @param operator 当前操作者
     * @param taskId   任务 id
     * @param limit    最多返回条数（控制台默认 10，最大 100）
     * @return 执行记录列表
     */
    List<TaskRun> listRuns(User operator, long taskId, int limit);

    /**
     * 查询单条执行记录详情：先根据记录找到所属任务，再校验该任务对操作者可见。
     *
     * @param operator 当前操作者
     * @param runId    执行记录 id
     * @return 执行记录（包含 output 与 errorMsg）
     */
    TaskRun getRun(User operator, long runId);
}
