package com.minischeduler.model;

/** 用户角色：决定权限范围（管理员可管理所有任务，开发者只能管理自己的任务）。 */
public enum Role {
    /** 管理员，由建表脚本预置，注册接口不会创建该角色。 */
    ADMIN,
    /** 普通开发者，注册接口创建的用户都是该角色。 */
    DEVELOPER
}
