package com.minischeduler.dao.jdbc;

import com.minischeduler.dao.TaskDao;
import com.minischeduler.exception.DaoException;
import com.minischeduler.model.Priority;
import com.minischeduler.model.ScheduleType;
import com.minischeduler.model.Task;
import com.minischeduler.model.TaskType;
import com.minischeduler.model.TriggerMode;
import com.minischeduler.util.DbUtil;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * TaskDao 的 JDBC 实现：负责 t_task 表的增删改查，以及按标签查询时的多表 JOIN。
 *
 * <p>约定：
 * <ul>
 *   <li>枚举字段在数据库中保存为枚举名（如 SHELL、SCHEDULE），读取时用 valueOf 转回枚举；</li>
 *   <li>可为 NULL 的列（schedule_type、schedule_expr、next_run_time、last_alert_time）读写都要判空；</li>
 *   <li>created_at、updated_at 由数据库维护，插入和更新都不写这两列。</li>
 * </ul>
 */
public class JdbcTaskDao implements TaskDao {

    // 注意：所有 SQL 都是完整的静态字符串，用户输入一律通过 ? 占位符传入，不做字符串拼接
    private static final String SQL_INSERT = """
            INSERT INTO t_task (user_id, name, task_type, params, trigger_mode, schedule_type,
                                schedule_expr, priority, timeout_sec, retry_limit, retry_interval_sec,
                                retry_backoff, alert_after_fails, alert_silence_sec, enabled,
                                next_run_time, consecutive_fails, last_alert_time)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String SQL_UPDATE = """
            UPDATE t_task
            SET name = ?, task_type = ?, params = ?, trigger_mode = ?, schedule_type = ?,
                schedule_expr = ?, priority = ?, timeout_sec = ?, retry_limit = ?,
                retry_interval_sec = ?, retry_backoff = ?, alert_after_fails = ?,
                alert_silence_sec = ?, enabled = ?, next_run_time = ?, consecutive_fails = ?,
                last_alert_time = ?
            WHERE id = ?
            """;

    private static final String SQL_FIND_BY_ID = """
            SELECT id, user_id, name, task_type, params, trigger_mode, schedule_type, schedule_expr,
                   priority, timeout_sec, retry_limit, retry_interval_sec, retry_backoff,
                   alert_after_fails, alert_silence_sec, enabled, next_run_time, consecutive_fails,
                   last_alert_time, created_at, updated_at
            FROM t_task
            WHERE id = ?
            """;

    private static final String SQL_FIND_BY_USER_ID = """
            SELECT id, user_id, name, task_type, params, trigger_mode, schedule_type, schedule_expr,
                   priority, timeout_sec, retry_limit, retry_interval_sec, retry_backoff,
                   alert_after_fails, alert_silence_sec, enabled, next_run_time, consecutive_fails,
                   last_alert_time, created_at, updated_at
            FROM t_task
            WHERE user_id = ?
            ORDER BY id ASC
            """;

    private static final String SQL_FIND_ALL = """
            SELECT id, user_id, name, task_type, params, trigger_mode, schedule_type, schedule_expr,
                   priority, timeout_sec, retry_limit, retry_interval_sec, retry_backoff,
                   alert_after_fails, alert_silence_sec, enabled, next_run_time, consecutive_fails,
                   last_alert_time, created_at, updated_at
            FROM t_task
            ORDER BY id ASC
            """;

    private static final String SQL_FIND_DUE = """
            SELECT id, user_id, name, task_type, params, trigger_mode, schedule_type, schedule_expr,
                   priority, timeout_sec, retry_limit, retry_interval_sec, retry_backoff,
                   alert_after_fails, alert_silence_sec, enabled, next_run_time, consecutive_fails,
                   last_alert_time, created_at, updated_at
            FROM t_task
            WHERE enabled = 1
              AND trigger_mode = 'SCHEDULE'
              AND next_run_time IS NOT NULL
              AND next_run_time <= ?
            ORDER BY next_run_time ASC, id ASC
            """;

    private static final String SQL_UPDATE_NEXT_RUN_TIME =
            "UPDATE t_task SET next_run_time = ? WHERE id = ?";

    private static final String SQL_UPDATE_RUNTIME_STATE =
            "UPDATE t_task SET consecutive_fails = ?, last_alert_time = ? WHERE id = ?";

    private static final String SQL_DELETE_BY_ID = "DELETE FROM t_task WHERE id = ?";

    private static final String SQL_COUNT_ENABLED_BY_USER_ID =
            "SELECT COUNT(*) FROM t_task WHERE user_id = ? AND enabled = 1";

    private static final String SQL_FIND_BY_TAG = """
            SELECT t.id, t.user_id, t.name, t.task_type, t.params, t.trigger_mode, t.schedule_type,
                   t.schedule_expr, t.priority, t.timeout_sec, t.retry_limit, t.retry_interval_sec,
                   t.retry_backoff, t.alert_after_fails, t.alert_silence_sec, t.enabled,
                   t.next_run_time, t.consecutive_fails, t.last_alert_time, t.created_at, t.updated_at
            FROM t_task t
            JOIN t_task_tag tt ON tt.task_id = t.id
            JOIN t_tag g ON g.id = tt.tag_id
            WHERE t.user_id = ? AND g.name = ?
            ORDER BY t.id ASC
            """;

    @Override
    public long insert(Task task) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_INSERT, Statement.RETURN_GENERATED_KEYS)) {
            // 第 1 个 ? 是归属用户，剩下 17 个字段与 update 共用同一段绑定逻辑
            ps.setLong(1, task.getUserId());
            bindTaskFields(ps, task, 2);
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new DaoException("插入任务后未取得自增主键", null);
                }
                long id = keys.getLong(1);
                task.setId(id);         // 回填 id，Service 后续绑定标签、依赖时要用
                return id;
            }
        } catch (SQLException e) {
            // 例如同一用户任务重名触发 uk_task_user_name 唯一索引冲突
            throw new DaoException("插入任务失败", e);
        }
    }

    @Override
    public void update(Task task) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_UPDATE)) {
            bindTaskFields(ps, task, 1);
            ps.setLong(18, task.getId());       // 最后一个 ? 是 WHERE id = ?
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DaoException("更新任务失败，taskId=" + task.getId(), e);
        }
    }

    @Override
    public Task findById(long id) {
        return queryOne(SQL_FIND_BY_ID, id);
    }

    @Override
    public List<Task> findByUserId(long userId) {
        return queryList(SQL_FIND_BY_USER_ID, userId);
    }

    @Override
    public List<Task> findAll() {
        return queryList(SQL_FIND_ALL);
    }

    @Override
    public List<Task> findDueTasks(LocalDateTime now) {
        // LocalDateTime 通过 Timestamp.valueOf 转成 JDBC 能识别的 Timestamp
        return queryList(SQL_FIND_DUE, Timestamp.valueOf(now));
    }

    @Override
    public void updateNextRunTime(long taskId, LocalDateTime nextRunTime) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_UPDATE_NEXT_RUN_TIME)) {
            setNullableDateTime(ps, 1, nextRunTime);    // 允许为 null，例如停用任务时清空
            ps.setLong(2, taskId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DaoException("更新任务下次执行时间失败，taskId=" + taskId, e);
        }
    }

    @Override
    public void updateRuntimeState(long taskId, int consecutiveFails, LocalDateTime lastAlertTime) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_UPDATE_RUNTIME_STATE)) {
            ps.setInt(1, consecutiveFails);
            setNullableDateTime(ps, 2, lastAlertTime);
            ps.setLong(3, taskId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DaoException("更新任务运行状态失败，taskId=" + taskId, e);
        }
    }

    @Override
    public void deleteById(long taskId) {
        // 子表的外键是 ON DELETE CASCADE，删除主表任务后关联数据由数据库自动清理
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_DELETE_BY_ID)) {
            ps.setLong(1, taskId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DaoException("删除任务失败，taskId=" + taskId, e);
        }
    }

    @Override
    public int countEnabledByUserId(long userId) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_COUNT_ENABLED_BY_USER_ID)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw new DaoException("统计用户启用任务数失败，userId=" + userId, e);
        }
    }

    @Override
    public List<Task> findByTag(long userId, String tagName) {
        // 三表 JOIN：t_task → t_task_tag → t_tag，按用户和标签名过滤
        return queryList(SQL_FIND_BY_TAG, userId, tagName);
    }

    /* ===================== 以下为私有辅助方法 ===================== */

    /**
     * 绑定任务的 17 个可变字段（insert 与 update 共用）。
     *
     * @param start 第一列在 PreparedStatement 中的参数下标：
     *              insert 为 2（第 1 个是 user_id），update 为 1
     */
    private static void bindTaskFields(PreparedStatement ps, Task task, int start) throws SQLException {
        ps.setString(start, task.getName());
        ps.setString(start + 1, task.getTaskType().name());
        ps.setString(start + 2, task.getParams());
        ps.setString(start + 3, task.getTriggerMode().name());
        // SCHEDULE 任务才有调度方式与表达式，DEPENDENT 任务这两列为 NULL
        ps.setString(start + 4, task.getScheduleType() == null ? null : task.getScheduleType().name());
        ps.setString(start + 5, task.getScheduleExpr());
        ps.setString(start + 6, task.getPriority().name());
        ps.setInt(start + 7, task.getTimeoutSec());
        ps.setInt(start + 8, task.getRetryLimit());
        ps.setInt(start + 9, task.getRetryIntervalSec());
        ps.setBoolean(start + 10, task.isRetryBackoff());
        ps.setInt(start + 11, task.getAlertAfterFails());
        ps.setInt(start + 12, task.getAlertSilenceSec());
        ps.setBoolean(start + 13, task.isEnabled());
        setNullableDateTime(ps, start + 14, task.getNextRunTime());
        ps.setInt(start + 15, task.getConsecutiveFails());
        setNullableDateTime(ps, start + 16, task.getLastAlertTime());
    }

    /** 查询单个任务；没有结果返回 null。 */
    private Task queryOne(String sql, Object... params) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            setParameters(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        } catch (SQLException e) {
            throw new DaoException("查询任务失败", e);
        }
    }

    /** 查询任务列表；没有结果返回空列表（不是 null，调用方可直接遍历）。 */
    private List<Task> queryList(String sql, Object... params) {
        List<Task> tasks = new ArrayList<>();
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            setParameters(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    tasks.add(mapRow(rs));
                }
            }
            return tasks;
        } catch (SQLException e) {
            throw new DaoException("查询任务列表失败", e);
        }
    }

    /** 依次把可变参数填进 ? 占位符；JDBC 参数下标从 1 开始。 */
    private static void setParameters(PreparedStatement ps, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            ps.setObject(i + 1, params[i]);
        }
    }

    /** 把结果集当前行映射成 Task 对象。 */
    private Task mapRow(ResultSet rs) throws SQLException {
        Task task = new Task();
        task.setId(rs.getLong("id"));
        task.setUserId(rs.getLong("user_id"));
        task.setName(rs.getString("name"));
        task.setTaskType(TaskType.valueOf(rs.getString("task_type")));
        task.setParams(rs.getString("params"));
        task.setTriggerMode(TriggerMode.valueOf(rs.getString("trigger_mode")));
        String scheduleType = rs.getString("schedule_type");
        task.setScheduleType(scheduleType == null ? null : ScheduleType.valueOf(scheduleType));
        task.setScheduleExpr(rs.getString("schedule_expr"));
        task.setPriority(Priority.valueOf(rs.getString("priority")));
        task.setTimeoutSec(rs.getInt("timeout_sec"));
        task.setRetryLimit(rs.getInt("retry_limit"));
        task.setRetryIntervalSec(rs.getInt("retry_interval_sec"));
        task.setRetryBackoff(rs.getBoolean("retry_backoff"));
        task.setAlertAfterFails(rs.getInt("alert_after_fails"));
        task.setAlertSilenceSec(rs.getInt("alert_silence_sec"));
        task.setEnabled(rs.getBoolean("enabled"));
        task.setNextRunTime(toLocalDateTime(rs.getTimestamp("next_run_time")));
        task.setConsecutiveFails(rs.getInt("consecutive_fails"));
        task.setLastAlertTime(toLocalDateTime(rs.getTimestamp("last_alert_time")));
        task.setCreatedAt(toLocalDateTime(rs.getTimestamp("created_at")));
        task.setUpdatedAt(toLocalDateTime(rs.getTimestamp("updated_at")));
        return task;
    }

    /** Timestamp → LocalDateTime，NULL 保持 NULL。 */
    private static LocalDateTime toLocalDateTime(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toLocalDateTime();
    }

    /** 写入可空的 DATETIME 参数：值为 null 时显式调用 setNull，否则 setTimestamp。 */
    private static void setNullableDateTime(PreparedStatement ps, int index, LocalDateTime value)
            throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.TIMESTAMP);
        } else {
            ps.setTimestamp(index, Timestamp.valueOf(value));
        }
    }
}
