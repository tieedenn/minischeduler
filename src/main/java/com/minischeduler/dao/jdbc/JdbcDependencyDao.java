package com.minischeduler.dao.jdbc;

import com.minischeduler.dao.DependencyDao;
import com.minischeduler.exception.DaoException;
import com.minischeduler.util.DbUtil;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * DependencyDao 的 JDBC 实现：读写 t_task_dependency 表（任务间的有向依赖边）。
 *
 * <p>表中 (task_id, depends_on_task_id) 是复合主键，含义是
 * “task_id 依赖 depends_on_task_id”，即后者执行成功是前者被触发的前提。
 * 环检测、前置存在性、数量上限等业务规则在 Service 层完成，DAO 只负责单表读写。
 */
public class JdbcDependencyDao implements DependencyDao {

    private static final String SQL_INSERT =
            "INSERT INTO t_task_dependency (task_id, depends_on_task_id) VALUES (?, ?)";

    private static final String SQL_DELETE =
            "DELETE FROM t_task_dependency WHERE task_id = ? AND depends_on_task_id = ?";

    private static final String SQL_FIND_PREREQ_IDS =
            "SELECT depends_on_task_id FROM t_task_dependency WHERE task_id = ? ORDER BY depends_on_task_id ASC";

    private static final String SQL_FIND_DEPENDENT_IDS =
            "SELECT task_id FROM t_task_dependency WHERE depends_on_task_id = ? ORDER BY task_id ASC";

    private static final String SQL_EXISTS =
            "SELECT 1 FROM t_task_dependency WHERE task_id = ? AND depends_on_task_id = ? LIMIT 1";

    @Override
    public void insert(long taskId, long dependsOnTaskId) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_INSERT)) {
            ps.setLong(1, taskId);
            ps.setLong(2, dependsOnTaskId);
            ps.executeUpdate();
        } catch (SQLException e) {
            // 重复建边会触发复合主键冲突，自依赖会触发 chk_dep_not_self 约束
            throw new DaoException("新增任务依赖失败，taskId=" + taskId + "，prereqId=" + dependsOnTaskId, e);
        }
    }

    @Override
    public void delete(long taskId, long dependsOnTaskId) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_DELETE)) {
            ps.setLong(1, taskId);
            ps.setLong(2, dependsOnTaskId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DaoException("删除任务依赖失败，taskId=" + taskId + "，prereqId=" + dependsOnTaskId, e);
        }
    }

    @Override
    public List<Long> findPrereqIds(long taskId) {
        return queryIds(SQL_FIND_PREREQ_IDS, taskId);
    }

    @Override
    public List<Long> findDependentIds(long dependsOnTaskId) {
        return queryIds(SQL_FIND_DEPENDENT_IDS, dependsOnTaskId);
    }

    @Override
    public boolean exists(long taskId, long dependsOnTaskId) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_EXISTS)) {
            ps.setLong(1, taskId);
            ps.setLong(2, dependsOnTaskId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new DaoException("判断任务依赖是否存在失败，taskId=" + taskId + "，prereqId=" + dependsOnTaskId, e);
        }
    }

    /* ===================== 以下为私有辅助方法 ===================== */

    /** 两个查询都只返回一列 BIGINT id，抽成公共方法；没有结果返回空列表。 */
    private List<Long> queryIds(String sql, long param) {
        List<Long> ids = new ArrayList<>();
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getLong(1));
                }
            }
            return ids;
        } catch (SQLException e) {
            throw new DaoException("查询任务依赖失败", e);
        }
    }
}
