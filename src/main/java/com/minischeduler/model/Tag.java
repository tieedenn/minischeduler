package com.minischeduler.model;

import java.time.LocalDateTime;

/**
 * 标签，对应 t_tag 表。
 */
public class Tag {

    private long id;                       // 主键，自增
    private String name;                   // 标签名，全局唯一
    private LocalDateTime createdAt;       // 创建时间，由数据库默认值生成

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
