package com.minischeduler.dao.jdbc;

import com.minischeduler.dao.NotificationDao;
import com.minischeduler.exception.DaoException;
import com.minischeduler.model.Notification;
import com.minischeduler.model.NotifyStatus;
import com.minischeduler.util.DbUtil;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/**
 * NotificationDao 的 JDBC 实现：读写 t_notification 表（失败告警通知记录）。
 */
public class JdbcNotificationDao implements NotificationDao {

    private static final String SQL_INSERT = """
            INSERT INTO t_notification (user_id, task_id, run_id, channel, content, status)
            VALUES (?, ?, ?, ?, ?, ?)
            """;

    private static final String SQL_FIND_RECENT_BY_USER_ID = """
            SELECT id, user_id, task_id, run_id, channel, content, status, created_at
            FROM t_notification
            WHERE user_id = ?
            ORDER BY id DESC
            LIMIT ?
            """;

    @Override
    public long insert(Notification notification) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, notification.getUserId());
            ps.setLong(2, notification.getTaskId());
            // run_id 可为 NULL（例如与具体某次执行无关的通知）
            if (notification.getRunId() == null) {
                ps.setNull(3, Types.BIGINT);
            } else {
                ps.setLong(3, notification.getRunId());
            }
            ps.setString(4, notification.getChannel());
            ps.setString(5, notification.getContent());
            ps.setString(6, notification.getStatus().name());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new DaoException("插入通知记录后未取得自增主键", null);
                }
                long id = keys.getLong(1);
                notification.setId(id);
                return id;
            }
        } catch (SQLException e) {
            throw new DaoException("插入通知记录失败，taskId=" + notification.getTaskId(), e);
        }
    }

    @Override
    public List<Notification> findRecentByUserId(long userId, int limit) {
        List<Notification> notifications = new ArrayList<>();
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_FIND_RECENT_BY_USER_ID)) {
            ps.setLong(1, userId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    notifications.add(mapRow(rs));
                }
            }
            return notifications;
        } catch (SQLException e) {
            throw new DaoException("查询用户通知失败，userId=" + userId, e);
        }
    }

    /* ===================== 以下为私有辅助方法 ===================== */

    /** 把结果集当前行映射成 Notification 对象。 */
    private Notification mapRow(ResultSet rs) throws SQLException {
        Notification notification = new Notification();
        notification.setId(rs.getLong("id"));
        notification.setUserId(rs.getLong("user_id"));
        notification.setTaskId(rs.getLong("task_id"));
        // run_id 可为 NULL：先用 getLong 读，再用 wasNull 判断是否真的是 NULL
        long runId = rs.getLong("run_id");
        notification.setRunId(rs.wasNull() ? null : runId);
        notification.setChannel(rs.getString("channel"));
        notification.setContent(rs.getString("content"));
        notification.setStatus(NotifyStatus.valueOf(rs.getString("status")));
        Timestamp createdAt = rs.getTimestamp("created_at");
        notification.setCreatedAt(createdAt == null ? null : createdAt.toLocalDateTime());
        return notification;
    }
}
