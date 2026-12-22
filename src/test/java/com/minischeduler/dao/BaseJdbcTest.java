package com.minischeduler.dao;

import com.minischeduler.dao.jdbc.JdbcUserDao;
import com.minischeduler.model.AdminUser;
import com.minischeduler.model.DeveloperUser;
import com.minischeduler.model.Priority;
import com.minischeduler.model.Role;
import com.minischeduler.model.ScheduleType;
import com.minischeduler.model.Task;
import com.minischeduler.model.TaskType;
import com.minischeduler.model.TriggerMode;
import com.minischeduler.model.User;
import com.minischeduler.util.DbUtil;
import org.junit.Before;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;

/**
 * DAO 集成测试基类（规格书 8.1：集成测试连接独立测试库 minischeduler_test）。
 *
 * <p>每个测试方法执行前做两件事：
 * <ol>
 *   <li>校验当前连接的是 minischeduler_test，如果误连正式库 minischeduler 直接抛异常，
 *       避免清表时把示例数据或真实数据删掉；</li>
 *   <li>按“先子表后父表”的顺序清空 7 张表，保证每个测试从干净的数据开始。</li>
 * </ol>
 */
public abstract class BaseJdbcTest {

    /** 集成测试唯一允许连接的数据库名。 */
    protected static final String TEST_DATABASE = "minischeduler_test";

    @Before
    public void cleanDatabase() throws SQLException {
        try (Connection conn = DbUtil.getConnection();
             Statement st = conn.createStatement()) {
            String catalog = conn.getCatalog();
            if (!TEST_DATABASE.equals(catalog)) {
                throw new IllegalStateException("集成测试只能连接测试库 " + TEST_DATABASE
                        + "，当前连接的是 " + catalog + "，请检查 src/test/resources/db.yml");
            }
            // 先删子表再删父表，避免触发外键约束
            st.executeUpdate("DELETE FROM t_notification");
            st.executeUpdate("DELETE FROM t_task_run");
            st.executeUpdate("DELETE FROM t_task_tag");
            st.executeUpdate("DELETE FROM t_task_dependency");
            st.executeUpdate("DELETE FROM t_task");
            st.executeUpdate("DELETE FROM t_tag");
            st.executeUpdate("DELETE FROM t_user");
        }
    }

    /** 构造一个未落库的用户对象。 */
    protected User newUser(String username, Role role) {
        User user = (role == Role.ADMIN) ? new AdminUser() : new DeveloperUser();
        user.setUsername(username);
        user.setPasswordHash("hash-" + username);
        user.setSalt("salt-" + username);
        user.setRole(role);
        return user;
    }

    /** 插入一个用户并返回（id 已回填）。 */
    protected User insertUser(String username, Role role) {
        User user = newUser(username, role);
        new JdbcUserDao().insert(user);
        return user;
    }

    /** 构造一个默认任务：SCHEDULE、固定间隔 30 秒、启用、下次执行时间为当前整秒。 */
    protected Task newTask(long userId, String name) {
        return newTask(userId, name, TriggerMode.SCHEDULE, true, now());
    }

    /** 构造任务，按需指定触发方式、是否启用、下次执行时间。 */
    protected Task newTask(long userId, String name, TriggerMode triggerMode,
                           boolean enabled, LocalDateTime nextRunTime) {
        Task task = new Task();
        task.setUserId(userId);
        task.setName(name);
        task.setTaskType(TaskType.SHELL);
        task.setParams("echo " + name);
        task.setTriggerMode(triggerMode);
        if (triggerMode == TriggerMode.SCHEDULE) {
            task.setScheduleType(ScheduleType.FIXED_RATE);
            task.setScheduleExpr("30");
        }
        task.setPriority(Priority.NORMAL);
        task.setTimeoutSec(30);
        task.setRetryLimit(1);
        task.setRetryIntervalSec(5);
        task.setRetryBackoff(true);
        task.setAlertAfterFails(1);
        task.setAlertSilenceSec(300);
        task.setEnabled(enabled);
        task.setNextRunTime(nextRunTime);
        task.setConsecutiveFails(0);
        task.setLastAlertTime(null);
        return task;
    }

    /**
     * 当前时间截断到秒。
     * MySQL DATETIME 默认不保存毫秒，写入后读出来只有秒级精度；
     * 测试里统一用整秒时间，才能用 assertEquals 精确比较。
     */
    protected static LocalDateTime now() {
        return LocalDateTime.now().withNano(0);
    }
}
