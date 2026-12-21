package com.minischeduler.model;

import java.time.LocalDateTime;

/**
 * 用户抽象基类，对应 t_user 表。
 * 权限判定交给子类实现（多态）。
 */
public abstract class User {

    private long id;                       // 主键，自增
    private String username;               // 登录名，全局唯一
    private String passwordHash;           // SHA-256(salt + 明文) 的 64 位十六进制摘要
    private String salt;                   // 32 位十六进制随机盐
    private Role role;                     // 角色：ADMIN / DEVELOPER
    private LocalDateTime createdAt;       // 注册时间，由数据库默认值生成

    /** 角色名称，如 "ADMIN"、"DEVELOPER"。 */
    public abstract String roleName();

    /** 当前用户是否可以管理（查看、修改、启停、删除）指定任务。 */
    public abstract boolean canManageTask(Task task);

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getSalt() {
        return salt;
    }

    public void setSalt(String salt) {
        this.salt = salt;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
