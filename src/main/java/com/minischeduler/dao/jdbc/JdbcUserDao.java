package com.minischeduler.dao.jdbc;

import com.minischeduler.dao.UserDao;
import com.minischeduler.exception.DaoException;
import com.minischeduler.model.AdminUser;
import com.minischeduler.model.DeveloperUser;
import com.minischeduler.model.Role;
import com.minischeduler.model.User;
import com.minischeduler.util.DbUtil;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;

/**
 * UserDao 的 JDBC 实现：读写 t_user 表，并按 role 列把一行记录映射成对应的 User 子类。
 *
 * <p>遵循规格书 5.3 的 JDBC 实现要求：全部使用 PreparedStatement 参数化 SQL；
 * Connection、PreparedStatement、ResultSet 一律用 try-with-resources 自动关闭；
 * SQLException 统一包装为 DaoException 抛出；连接从 {@link DbUtil} 获取。
 */
public class JdbcUserDao implements UserDao {

    private static final String SQL_INSERT =
            "INSERT INTO t_user (username, password_hash, salt, role) VALUES (?, ?, ?, ?)";
    private static final String SQL_FIND_BY_ID =
            "SELECT id, username, password_hash, salt, role, created_at FROM t_user WHERE id = ?";
    private static final String SQL_FIND_BY_USERNAME =
            "SELECT id, username, password_hash, salt, role, created_at FROM t_user WHERE username = ?";
    private static final String SQL_EXISTS_BY_USERNAME =
            "SELECT 1 FROM t_user WHERE username = ? LIMIT 1";

    @Override
    public long insert(User user) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_INSERT, Statement.RETURN_GENERATED_KEYS)) {
            // 参数下标从 1 开始，与 SQL 中 ? 的顺序一一对应
            ps.setString(1, user.getUsername());
            ps.setString(2, user.getPasswordHash());
            ps.setString(3, user.getSalt());
            ps.setString(4, user.getRole().name());
            ps.executeUpdate();

            // 取回数据库生成的自增主键，并回填到对象，方便调用方继续使用
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new DaoException("插入用户后未取得自增主键", null);
                }
                long id = keys.getLong(1);
                user.setId(id);
                return id;
            }
        } catch (SQLException e) {
            // 例如用户名唯一索引冲突（error code 1062），保留原始异常便于排查
            throw new DaoException("插入用户失败", e);
        }
    }

    @Override
    public User findById(long id) {
        return queryOne(SQL_FIND_BY_ID, id);
    }

    @Override
    public User findByUsername(String username) {
        return queryOne(SQL_FIND_BY_USERNAME, username);
    }

    @Override
    public boolean existsByUsername(String username) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_EXISTS_BY_USERNAME)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();       // 能取到行说明用户名已存在
            }
        } catch (SQLException e) {
            throw new DaoException("查询用户名是否存在失败", e);
        }
    }

    /**
     * 两个查询只差 WHERE 条件，抽成一个私有方法；params 是可变参数，可以传 0 到多个。
     * 没有查询结果时返回 null。
     */
    private User queryOne(String sql, Object... params) {
        try (Connection conn = DbUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);     // JDBC 下标从 1 开始，数组下标从 0 开始
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        } catch (SQLException e) {
            throw new DaoException("查询用户失败", e);
        }
    }

    /** 把结果集当前行转成对象：按 role 决定 new 哪个子类（多态）。 */
    private User mapRow(ResultSet rs) throws SQLException {
        Role role = Role.valueOf(rs.getString("role"));
        User user = (role == Role.ADMIN) ? new AdminUser() : new DeveloperUser();
        user.setId(rs.getLong("id"));
        user.setUsername(rs.getString("username"));
        user.setPasswordHash(rs.getString("password_hash"));
        user.setSalt(rs.getString("salt"));
        user.setRole(role);
        Timestamp createdAt = rs.getTimestamp("created_at");
        if (createdAt != null) {
            user.setCreatedAt(createdAt.toLocalDateTime());
        }
        return user;
    }
}
