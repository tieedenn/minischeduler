package com.minischeduler.model;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * UT04：权限判定单元测试（不连数据库）。
 *
 * <p>本测试覆盖模型层的多态权限规则：AdminUser 可管理任意任务，
 * DeveloperUser 只能管理自己的任务。“越权抛 403”属于 Service 层业务校验，
 * 等 TaskServiceImpl 完成后在 IT04 TaskServiceTest 中补充断言。
 */
public class PermissionTest {

    /** 构造一个属于指定 userId 的任务，只用到 id 与 userId 两个字段。 */
    private Task taskOwnedBy(long userId) {
        Task task = new Task();
        task.setId(100L);
        task.setUserId(userId);
        return task;
    }

    @Test
    public void test_canManageTask_adminManagesOthersTask_returnsTrue() {
        AdminUser admin = new AdminUser();
        admin.setId(1L);

        assertTrue(admin.canManageTask(taskOwnedBy(2L)));
    }

    @Test
    public void test_canManageTask_developerManagesOwnTask_returnsTrue() {
        DeveloperUser developer = new DeveloperUser();
        developer.setId(2L);

        assertTrue(developer.canManageTask(taskOwnedBy(2L)));
    }

    @Test
    public void test_canManageTask_developerManagesOthersTask_returnsFalse() {
        DeveloperUser developer = new DeveloperUser();
        developer.setId(2L);

        assertFalse(developer.canManageTask(taskOwnedBy(3L)));
    }

    @Test
    public void test_canManageTask_developerWithNullTask_returnsFalse() {
        DeveloperUser developer = new DeveloperUser();
        developer.setId(2L);

        assertFalse(developer.canManageTask(null));
    }

    @Test
    public void test_roleName_adminAndDeveloper_returnsExpectedNames() {
        assertEquals("ADMIN", new AdminUser().roleName());
        assertEquals("DEVELOPER", new DeveloperUser().roleName());
    }

    @Test
    public void test_canManageTask_nullTaskWithAdmin_returnsTrue() {
        // AdminUser 的规则是“任何任务都可管理”，实现上直接返回 true
        AdminUser admin = new AdminUser();
        admin.setId(1L);

        assertTrue(admin.canManageTask(null));
    }
}
