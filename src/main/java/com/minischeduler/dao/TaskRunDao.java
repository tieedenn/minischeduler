package com.minischeduler.dao;

import com.minischeduler.model.TaskRun;

import java.util.List;

/**
 * 执行记录表 t_task_run 的数据访问接口。每次执行尝试对应一条记录。
 */
public interface TaskRunDao {

    /**
     * 插入一条执行记录（id 由数据库自增生成）。
     *
     * @param run 待插入记录，至少填好 taskId、triggerSource、status、attemptNo
     * @return 数据库生成的自增主键 id，同时回填到 run.id
     */
    long insert(TaskRun run);

    /**
     * 更新执行记录的终态字段：status、skipReason、endTime、durationMs、exitCode、output、errorMsg。
     *
     * @param run 携带最新终态字段的执行记录，必须包含 id
     */
    void update(TaskRun run);

    /**
     * 按主键查询执行记录。
     *
     * @param id 执行记录 id
     * @return 执行记录；不存在返回 null
     */
    TaskRun findById(long id);

    /**
     * 查询某个任务最近的执行记录，按 id 倒序（最新的在前）。
     *
     * @param taskId 任务 id
     * @param limit  最多返回条数
     * @return 执行记录列表（没有时返回空列表）
     */
    List<TaskRun> findRecentByTaskId(long taskId, int limit);

    /**
     * 查询某个任务最近一条“有效终态”的执行记录，用于依赖触发与告警判断。
     * 有效终态指 status 为 SUCCESS、FAILED 或 TIMEOUT（排除 RUNNING、SKIPPED、REJECTED）。
     *
     * @param taskId 任务 id
     * @return 最近一条有效终态的记录；没有返回 null
     */
    TaskRun findLatestValidByTaskId(long taskId);
}
