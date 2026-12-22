package com.minischeduler.dao.jdbc;

import com.minischeduler.dao.TagDao;
import com.minischeduler.exception.DaoException;
import com.minischeduler.model.Tag;
import com.minischeduler.util.DbUtil;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

/**
 * TagDao 的 JDBC 实现：负责 t_tag（标签字典）与 t_task_tag（任务-标签关联）两张表的读写。
 *
 * <p>{@link #findOrCreate(String)} 采用“先查后插 + 唯一索引冲突重查”的方式，
 * 保证同名标签只存在一条，也能应对并发插入。
 */
public class JdbcTagDao implements TagDao {

    private static final String SQL_FIND_ID_BY_NAME = "SELECT id FROM t_tag WHERE name = ?";

    private static final String SQL_INSERT_TAG = "INSERT INTO t_tag (name) VALUES (?)";

    /**
     * 绑定关系：主键是 (task_id, tag_id)，重复绑定时触发主键冲突，
     * 用 ON DUPLICATE KEY UPDATE 把冲突变成“什么也不改”，实现幂等绑定。
     */
    private static final String SQL_BIND = """
            INSERT INTO t_task_tag (task_id, tag_id)
            VALUES (?, ?)
            ON DUPLICATE KEY UPDATE task_id = task_id
            """;

    private static final String SQL_UNBIND_ALL = "DELETE FROM t_task_tag WHERE task_id = ?";

    private static final String SQL_FIND_BY_TASK_ID = """
            SELECT g.id, g.name, g.created_at
            FROM t_tag g
            JOIN t_task_tag tt ON tt.tag_id = g.id
            WHERE tt.task_id = ?
            ORDER BY g.id ASC
            """;

    private static final String SQL_FIND_ALL = "SELECT id, name, created_at FROM t_tag ORDER BY id ASC";

    @Override
    public long findOrCreate(String name) {
        // 第一步：先查，绝大多数情况标签已经存在，直接返回 id
        Long existingId = findIdByName(name);
        if (existingId != null) {
            return existingId;
        }

        // 第二步：不存在则插入
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_INSERT_TAG, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new DaoException("插入标签后未取得自增主键", null);
                }
                return keys.getLong(1);
            }
        } catch (SQLException e) {
            // 第三步：并发场景下，另一个事务可能刚插入同名标签，唯一索引 uk_tag_name 冲突
            // （MySQL 错误码 1062 / SQLState 23000）。此时重新查询，拿到对方插入的 id。
            if (isDuplicateKey(e)) {
                Long id = findIdByName(name);
                if (id != null) {
                    return id;
                }
            }
            throw new DaoException("创建或查询标签失败，name=" + name, e);
        }
    }

    @Override
    public void bind(long taskId, long tagId) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_BIND)) {
            ps.setLong(1, taskId);
            ps.setLong(2, tagId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DaoException("绑定任务标签失败，taskId=" + taskId + "，tagId=" + tagId, e);
        }
    }

    @Override
    public void unbindAll(long taskId) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_UNBIND_ALL)) {
            ps.setLong(1, taskId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DaoException("清空任务标签失败，taskId=" + taskId, e);
        }
    }

    @Override
    public List<Tag> findByTaskId(long taskId) {
        List<Tag> tags = new ArrayList<>();
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_FIND_BY_TASK_ID)) {
            ps.setLong(1, taskId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    tags.add(mapRow(rs));
                }
            }
            return tags;
        } catch (SQLException e) {
            throw new DaoException("查询任务标签失败，taskId=" + taskId, e);
        }
    }

    @Override
    public List<Tag> findAll() {
        List<Tag> tags = new ArrayList<>();
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_FIND_ALL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                tags.add(mapRow(rs));
            }
            return tags;
        } catch (SQLException e) {
            throw new DaoException("查询全部标签失败", e);
        }
    }

    /* ===================== 以下为私有辅助方法 ===================== */

    /** 按名称查标签 id；不存在返回 null。 */
    private Long findIdByName(String name) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_FIND_ID_BY_NAME)) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        } catch (SQLException e) {
            throw new DaoException("按名称查询标签失败，name=" + name, e);
        }
    }

    /** 判断异常是否为唯一索引冲突（MySQL：error code 1062，SQLState 23000）。 */
    private static boolean isDuplicateKey(SQLException e) {
        return e.getErrorCode() == 1062 || "23000".equals(e.getSQLState());
    }

    /** 把结果集当前行映射成 Tag 对象。 */
    private Tag mapRow(ResultSet rs) throws SQLException {
        Tag tag = new Tag();
        tag.setId(rs.getLong("id"));
        tag.setName(rs.getString("name"));
        Timestamp createdAt = rs.getTimestamp("created_at");
        tag.setCreatedAt(createdAt == null ? null : createdAt.toLocalDateTime());
        return tag;
    }
}
