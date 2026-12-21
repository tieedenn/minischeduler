package com.minischeduler.dao;

import java.util.List;

/**
 * 任务依赖边表 t_task_dependency 的数据访问接口。
 *
 * <p>一条记录 (taskId, dependsOnTaskId) 表示“taskId 依赖 dependsOnTaskId”，
 * 即 dependsOnTaskId 是前置任务，taskId 是后置任务。
 */
public interface DependencyDao {

    /**
     * 新增一条依赖边：taskId 依赖 dependsOnTaskId。
     * 自依赖由数据库 CHECK 约束拦截，重复建边由复合主键拦截；业务校验在 Service 层完成。
     *
     * @param taskId          后置任务 id
     * @param dependsOnTaskId 前置任务 id
     */
    void insert(long taskId, long dependsOnTaskId);

    /**
     * 删除一条依赖边。
     *
     * @param taskId          后置任务 id
     * @param dependsOnTaskId 前置任务 id
     */
    void delete(long taskId, long dependsOnTaskId);

    /**
     * 查询某个任务的全部前置任务 id，按 id 升序。
     *
     * @param taskId 后置任务 id
     * @return 前置任务 id 列表（没有时返回空列表）
     */
    List<Long> findPrereqIds(long taskId);

    /**
     * 查询依赖某个任务的全部后置任务 id（前置任务成功后需要触发的任务），按 id 升序。
     *
     * @param dependsOnTaskId 前置任务 id
     * @return 后置任务 id 列表（没有时返回空列表）
     */
    List<Long> findDependentIds(long dependsOnTaskId);

    /**
     * 判断某条依赖边是否存在。
     *
     * @param taskId          后置任务 id
     * @param dependsOnTaskId 前置任务 id
     * @return 存在返回 true，否则返回 false
     */
    boolean exists(long taskId, long dependsOnTaskId);
}
