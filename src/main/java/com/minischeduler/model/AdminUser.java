package com.minischeduler.model;

/** 管理员：可以管理所有人的任务。 */
public class AdminUser extends User {

    @Override
    public String roleName() {
        return "ADMIN";
    }

    @Override
    public boolean canManageTask(Task task) {
        return true;
    }
}
