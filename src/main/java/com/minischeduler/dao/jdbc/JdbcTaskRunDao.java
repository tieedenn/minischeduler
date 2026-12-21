package com.minischeduler.dao.jdbc;

import com.minischeduler.dao.TaskRunDao;
import com.minischeduler.exception.DaoException;
import com.minischeduler.model.RunStatus;
import com.minischeduler.model.SkipReason;
import com.minischeduler.model.TaskRun;
import com.minischeduler.model.TriggerSource;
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
 * TaskRunDao 的 JDBC 实现：读写 t_task_run 表，每次执行尝试对应一行记录。
 *
 * <p>一条记录的生命周期：开始时插入（status=RUNNING，带 start_time），
 * 结束时调用 {@link #update(TaskRun)} 写入终态字段；被跳过或被拒绝时可直接插入终态记录。
 */
public class JdbcTaskRunDao implements TaskRunDao {

    private static final String SQL_INSERT = """
            INSERT INTO t_task_run (task_id, trigger_source, status, attempt_no, skip_reason,
                                    start_time, end_time, duration_ms, exit_code, output, error_msg)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String SQL_UPDATE = """
            UPDATE t_task_run
            SET status = ?, skip_reason = ?, end_time = ?, duration_ms = ?, exit_code = ?,
                output = ?, error_msg = ?
            WHERE id = ?
            """;

    private static final String SQL_FIND_BY_ID = """
            SELECT id, task_id, trigger_source, status, attempt_no, skip_reason, start_time, end_time,
                   duration_ms, exit_code, output, error_msg, created_at
            FROM t_task_run
            WHERE id = ?
            """;

    private static final String SQL_FIND_RECENT_BY_TASK_ID = """
            SELECT id, task_id, trigger_source, status, attempt_no, skip_reason, start_time, end_time,
                   duration_ms, exit_code, output, error_msg, created_at
            FROM t_task_run
            WHERE task_id = ?
            ORDER BY id DESC
            LIMIT ?
            """;

    private static final String SQL_FIND_LATEST_VALID_BY_TASK_ID = """
            SELECT id, task_id, trigger_source, status, attempt_no, skip_reason, start_time, end_time,
                   duration_ms, exit_code, output, error_msg, created_at
            FROM t_task_run
            WHERE task_id = ? AND status IN ('SUCCESS', 'FAILED', 'TIMEOUT')
            ORDER BY id DESC
            LIMIT 1
            """;

    @Override
    public long insert(TaskRun run) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, run.getTaskId());
            ps.setString(2, run.getTriggerSource().name());
            ps.setString(3, run.getStatus().name());
            ps.setInt(4, run.getAttemptNo());
            // skip_reason 只有 SKIPPED 记录才有值，其余情况存 NULL
            ps.setString(5, run.getSkipReason() == null ? null : run.getSkipReason().name());
            setNullableDateTime(ps, 6, run.getStartTime());
            setNullableDateTime(ps, 7, run.getEndTime());
            setNullableInt(ps, 8, run.getDurationMs());
            setNullableInt(ps, 9, run.getExitCode());
            ps.setString(10, run.getOutput());
            ps.setString(11, run.getErrorMsg());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new DaoException("插入执行记录后未取得自增主键", null);
                }
                long id = keys.getLong(1);
                run.setId(id);
                return id;
            }
        } catch (SQLException e) {
            throw new DaoException("插入执行记录失败，taskId=" + run.getTaskId(), e);
        }
    }

    @Override
    public void update(TaskRun run) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_UPDATE)) {
            ps.setString(1, run.getStatus().name());
            ps.setString(2, run.getSkipReason() == null ? null : run.getSkipReason().name());
            setNullableDateTime(ps, 3, run.getEndTime());
            setNullableInt(ps, 4, run.getDurationMs());
            setNullableInt(ps, 5, run.getExitCode());
            ps.setString(6, run.getOutput());
            ps.setString(7, run.getErrorMsg());
            ps.setLong(8, run.getId());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DaoException("更新执行记录失败，runId=" + run.getId(), e);
        }
    }

    @Override
    public TaskRun findById(long id) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_FIND_BY_ID)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        } catch (SQLException e) {
            throw new DaoException("查询执行记录失败，runId=" + id, e);
        }
    }

    @Override
    public List<TaskRun> findRecentByTaskId(long taskId, int limit) {
        List<TaskRun> runs = new ArrayList<>();
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_FIND_RECENT_BY_TASK_ID)) {
            ps.setLong(1, taskId);
            ps.setInt(2, limit);            // MySQL 的 LIMIT ? 支持用参数占位，避免拼接
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    runs.add(mapRow(rs));
                }
            }
            return runs;
        } catch (SQLException e) {
            throw new DaoException("查询任务最近执行记录失败，taskId=" + taskId, e);
        }
    }

    @Override
    public TaskRun findLatestValidByTaskId(long taskId) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_FIND_LATEST_VALID_BY_TASK_ID)) {
            ps.setLong(1, taskId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        } catch (SQLException e) {
            throw new DaoException("查询任务最近一条有效执行记录失败，taskId=" + taskId, e);
        }
    }

    /* ===================== 以下为私有辅助方法 ===================== */

    /** 把结果集当前行映射成 TaskRun 对象；可空列要还原成 null，而不是 0 或空串。 */
    private TaskRun mapRow(ResultSet rs) throws SQLException {
        TaskRun run = new TaskRun();
        run.setId(rs.getLong("id"));
        run.setTaskId(rs.getLong("task_id"));
        run.setTriggerSource(TriggerSource.valueOf(rs.getString("trigger_source")));
        run.setStatus(RunStatus.valueOf(rs.getString("status")));
        run.setAttemptNo(rs.getInt("attempt_no"));
        String skipReason = rs.getString("skip_reason");
        run.setSkipReason(skipReason == null ? null : SkipReason.valueOf(skipReason));
        run.setStartTime(toLocalDateTime(rs.getTimestamp("start_time")));
        run.setEndTime(toLocalDateTime(rs.getTimestamp("end_time")));

        // getInt 遇到 SQL NULL 会返回 0，必须紧接着用 wasNull() 判断，才能还原成 null
        int durationMs = rs.getInt("duration_ms");
        run.setDurationMs(rs.wasNull() ? null : durationMs);
        int exitCode = rs.getInt("exit_code");
        run.setExitCode(rs.wasNull() ? null : exitCode);

        run.setOutput(rs.getString("output"));
        run.setErrorMsg(rs.getString("error_msg"));
        run.setCreatedAt(toLocalDateTime(rs.getTimestamp("created_at")));
        return run;
    }

    /** Timestamp → LocalDateTime，NULL 保持 NULL。 */
    private static LocalDateTime toLocalDateTime(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toLocalDateTime();
    }

    /** 写入可空的 DATETIME 参数。 */
    private static void setNullableDateTime(PreparedStatement ps, int index, LocalDateTime value)
            throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.TIMESTAMP);
        } else {
            ps.setTimestamp(index, Timestamp.valueOf(value));
        }
    }

    /** 写入可空的 INT 参数（durationMs、exitCode 用包装类 Integer，可能就是 null）。 */
    private static void setNullableInt(PreparedStatement ps, int index, Integer value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.INTEGER);
        } else {
            ps.setInt(index, value);
        }
    }
}
