package com.minischeduler.service;

import com.minischeduler.dao.UserDao;
import com.minischeduler.dao.jdbc.JdbcUserDao;
import com.minischeduler.exception.BizException;
import com.minischeduler.exception.DaoException;
import com.minischeduler.model.DeveloperUser;
import com.minischeduler.model.Role;
import com.minischeduler.model.User;
import com.minischeduler.util.PasswordUtil;

import java.sql.SQLException;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 账号服务实现：注册与登录（F01）。
 *
 * <p>注册只创建 DEVELOPER 角色；密码经 {@link PasswordUtil} 加盐哈希后落库，
 * 明文只在内存中出现，不写日志、不入库。
 */
public class AuthServiceImpl implements AuthService {

    /** 用户名：3~32 位字母、数字、下划线。 */
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9_]{3,32}$");
    private static final int PASSWORD_MIN = 6;
    private static final int PASSWORD_MAX = 32;

    private final UserDao userDao;

    public AuthServiceImpl() {
        this(new JdbcUserDao());
    }

    public AuthServiceImpl(UserDao userDao) {
        this.userDao = Objects.requireNonNull(userDao, "userDao");
    }

    @Override
    public User register(String username, String rawPassword) {
        validateUsername(username);
        validatePassword(rawPassword);
        if (userDao.existsByUsername(username)) {
            throw new BizException(409, "用户名已存在: " + username);
        }

        String salt = PasswordUtil.generateSalt();
        DeveloperUser user = new DeveloperUser();
        user.setUsername(username);
        user.setSalt(salt);
        user.setPasswordHash(PasswordUtil.hash(rawPassword, salt));
        user.setRole(Role.DEVELOPER);
        try {
            userDao.insert(user);
        } catch (DaoException e) {
            // 并发注册同名用户时唯一索引冲突，也按 409 返回
            if (isDuplicateKey(e)) {
                throw new BizException(409, "用户名已存在: " + username);
            }
            throw e;
        }
        return user;
    }

    @Override
    public User login(String username, String rawPassword) {
        if (username == null || username.isBlank() || rawPassword == null || rawPassword.isEmpty()) {
            throw new BizException(400, "用户名和密码不能为空");
        }
        User user = userDao.findByUsername(username.trim());
        if (user == null || !PasswordUtil.verify(rawPassword, user.getSalt(), user.getPasswordHash())) {
            // 不区分“用户不存在”和“密码错误”，避免泄露账号是否存在
            throw new BizException(401, "用户名或密码错误");
        }
        return user;
    }

    private static void validateUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new BizException(400, "用户名不能为空");
        }
        if (!USERNAME_PATTERN.matcher(username).matches()) {
            throw new BizException(400, "用户名须为 3~32 位字母、数字或下划线");
        }
    }

    private static void validatePassword(String password) {
        if (password == null || password.isEmpty()) {
            throw new BizException(400, "密码不能为空");
        }
        if (password.length() < PASSWORD_MIN || password.length() > PASSWORD_MAX) {
            throw new BizException(400, "密码长度须为 6~32 位");
        }
    }

    /** 判断 DaoException 是否由 MySQL 唯一索引冲突（1062）引起。 */
    private static boolean isDuplicateKey(DaoException e) {
        Throwable cause = e.getCause();
        if (cause instanceof SQLException sql) {
            return sql.getErrorCode() == 1062 || "23000".equals(sql.getSQLState());
        }
        return false;
    }
}
