package com.minischeduler.model;

import java.time.LocalDateTime;

/**
 * 用户抽象基类，对应 t_user 表。
 * 权限判定交给子类实现（多态）。
 */
public abstract class User {

    private long id;
    private String username;
    private String passwordHash;
    private String salt;
    private Role role;
    private LocalDateTime createdAt;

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
