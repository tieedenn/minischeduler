package com.minischeduler.service;

import com.minischeduler.model.Tag;
import com.minischeduler.model.Task;
import com.minischeduler.model.User;

import java.util.List;

/**
 * 任务管理服务：任务的增删改、启停、查询与依赖边维护。
 *
 * <p>所有方法都接收当前操作者 {@code operator}，由实现类统一完成权限校验
 * （普通开发者只能操作自己的任务，管理员可操作全部任务）。
 * 业务校验失败的场景统一抛出 {@link com.minischeduler.exception.BizException}。
 */
public interface TaskService {

    /**
     * 创建任务。
     *
     * <p>校验参数范围、任务名唯一、调度表达式可解析、标签数量与长度、前置任务存在且无环；
     * 同一事务内写入任务、标签（按需创建并绑定）与依赖边，任一步失败整体回滚。
     * 创建成功后默认 enabled=1，并按调度规则计算首次 nextRunTime（DEPENDENT 任务为 null）。
     *
     * @param operator 当前操作者
     * @param form     任务参数表单，必填字段缺失抛 400
     * @return 创建完成的任务（含 id、nextRunTime）
     */
    Task create(User operator, TaskForm form);

    /**
     * 修改任务，只更新 form 中非 null 的字段。
     *
     * <p>正在执行中的任务不得修改调度字段（409）；修改调度字段后重新计算 nextRunTime；
     * tags / depIds 为 null 时保持不变，空列表表示清空。
     *
     * @param operator 当前操作者
     * @param taskId   任务 id
     * @param form     需要修改的字段
     * @return 修改后的任务
     */
    Task update(User operator, long taskId, TaskForm form);

    /**
     * 启用任务：置 enabled=1；SCHEDULE 任务从当前时间起重新计算 nextRunTime（不补跑），
     * DEPENDENT 任务只置位（nextRunTime 保持 null）。
     *
     * @param operator 当前操作者
     * @param taskId   任务 id
     */
    void enable(User operator, long taskId);

    /**
     * 停用任务：置 enabled=0 并把 nextRunTime 置 null，不删除执行记录。
     *
     * @param operator 当前操作者
     * @param taskId   任务 id
     */
    void disable(User operator, long taskId);

    /**
     * 删除任务；正在执行中的任务禁止删除（409），关联的执行记录、标签关联、
     * 依赖边与通知由数据库外键级联清理。
     *
     * @param operator 当前操作者
     * @param taskId   任务 id
     */
    void delete(User operator, long taskId);

    /**
     * 查询单个任务详情（含标签与前置依赖）。
     *
     * @param operator 当前操作者
     * @param taskId   任务 id
     * @return 任务对象
     */
    Task get(User operator, long taskId);

    /**
     * 按条件列出任务，结果按 id 升序。
     *
     * @param operator 当前操作者
     * @param tag      标签过滤，null 表示不过滤
     * @param enabled  启用状态过滤，null 表示不过滤
     * @param all      true 表示查看全部用户的任务，仅管理员可用（否则 403）；false 只返回自己的任务
     * @return 符合条件的任务列表
     */
    List<Task> list(User operator, String tag, Boolean enabled, boolean all);

    /**
     * 为任务新增一条前置依赖边：taskId 依赖 prereqId。
     *
     * <p>校验两个任务都存在且操作者有权查看、不得自依赖、前置数量不超上限、加入后依赖图不得成环。
     *
     * @param operator 当前操作者
     * @param taskId   后置任务 id
     * @param prereqId 前置任务 id
     */
    void addDependency(User operator, long taskId, long prereqId);

    /**
     * 删除一条前置依赖边。
     *
     * @param operator 当前操作者
     * @param taskId   后置任务 id
     * @param prereqId 前置任务 id
     */
    void removeDependency(User operator, long taskId, long prereqId);

    /**
     * 查询系统中全部标签（TAG_LIST 命令使用），按 id 升序。
     *
     * @param operator 当前操作者（需已登录）
     * @return 标签列表
     */
    List<Tag> listTags(User operator);
}
