package com.minischeduler.dao;

import com.minischeduler.model.Task;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 任务表 t_task 的数据访问接口。
 *
 * <p>查询类方法统一按 id 升序返回，便于控制台稳定展示；更新类方法不改变任务归属人。
 */
public interface TaskDao {

    /**
     * 插入新任务（id 由数据库自增生成）。
     *
     * @param task 待插入任务，业务字段与初始运行状态由调用方填好
     * @return 数据库生成的自增主键 id，同时回填到 task.id
     */
    long insert(Task task);

    /**
     * 全字段更新任务：覆盖除 id、user_id、created_at、updated_at 以外的全部字段
     * （updated_at 由数据库 ON UPDATE 自动维护）。
     *
     * @param task 携带最新字段值的任务对象，必须包含 id
     */
    void update(Task task);

    /**
     * 按主键查询任务。
     *
     * @param id 任务 id
     * @return 任务对象；不存在返回 null
     */
    Task findById(long id);

    /**
     * 查询某个用户拥有的全部任务，按 id 升序。
     *
     * @param userId 用户 id
     * @return 任务列表（没有任务时返回空列表）
     */
    List<Task> findByUserId(long userId);

    /**
     * 查询全部任务（管理员查看所有任务时使用），按 id 升序。
     *
     * @return 任务列表
     */
    List<Task> findAll();

    /**
     * 查询到期应执行的任务：enabled=1、trigger_mode='SCHEDULE' 且 next_run_time &lt;= now。
     * 结果按 next_run_time 升序（同一时间按 id 升序），供调度线程按顺序提交。
     *
     * @param now 当前时间
     * @return 到期任务列表（没有时返回空列表）
     */
    List<Task> findDueTasks(LocalDateTime now);

    /**
     * 只更新任务的下次执行时间（调度线程推进时间时使用，不触碰其他字段）。
     *
     * @param taskId      任务 id
     * @param nextRunTime 下次执行时间；传 null 表示清空（如停用任务）
     */
    void updateNextRunTime(long taskId, LocalDateTime nextRunTime);

    /**
     * 只更新任务的运行时状态：连续失败次数与最近一次告警时间。
     * 单独成方法是为了避免和 {@link #update(Task)} 互相覆盖并发修改的字段。
     *
     * @param taskId           任务 id
     * @param consecutiveFails 连续失败次数
     * @param lastAlertTime    最近一次发送告警的时间，可为 null
     */
    void updateRuntimeState(long taskId, int consecutiveFails, LocalDateTime lastAlertTime);

    /**
     * 按主键删除任务；关联的执行记录、标签关联、依赖边、通知由数据库外键级联清理。
     *
     * @param taskId 任务 id
     */
    void deleteById(long taskId);

    /**
     * 统计某个用户已启用的任务数量（用于配额校验）。
     *
     * @param userId 用户 id
     * @return enabled=1 的任务数
     */
    int countEnabledByUserId(long userId);

    /**
     * 查询某个用户下带有指定标签的任务，按 id 升序。
     *
     * @param userId  用户 id
     * @param tagName 标签名
     * @return 任务列表（没有匹配时返回空列表）
     */
    List<Task> findByTag(long userId, String tagName);
}
