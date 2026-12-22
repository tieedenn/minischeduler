package com.minischeduler.dao;

import com.minischeduler.model.Tag;

import java.util.List;

/**
 * 标签表 t_tag 与任务-标签关联表 t_task_tag 的数据访问接口。
 */
public interface TagDao {

    /**
     * 按名称查找标签，不存在则创建；存在则直接返回已有标签的 id。
     *
     * @param name 标签名（全局唯一）
     * @return 标签 id
     */
    long findOrCreate(String name);

    /**
     * 给任务绑定标签（已绑定时视为成功，不重复插入）。
     *
     * @param taskId 任务 id
     * @param tagId  标签 id
     */
    void bind(long taskId, long tagId);

    /**
     * 解除某个任务的全部标签关联（任务修改标签时先清空再重新绑定）。
     *
     * @param taskId 任务 id
     */
    void unbindAll(long taskId);

    /**
     * 查询某个任务已绑定的全部标签，按标签 id 升序。
     *
     * @param taskId 任务 id
     * @return 标签列表（没有时返回空列表）
     */
    List<Tag> findByTaskId(long taskId);

    /**
     * 查询全部标签（TAG_LIST 命令使用），按标签 id 升序。
     *
     * @return 标签列表（没有时返回空列表）
     */
    List<Tag> findAll();
}
