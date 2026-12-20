package com.minischeduler.model;

/** 开发者：只能管理自己的任务。 */
public class DeveloperUser extends User {

    @Override
    public String roleName() {
        return "DEVELOPER";
    }

    @Override
    public boolean canManageTask(Task task) {
        return task != null && task.getUserId() == getId();
    }
}
