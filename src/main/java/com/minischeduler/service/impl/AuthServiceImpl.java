package com.minischeduler.service.impl;

import com.minischeduler.service.AuthService;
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

/**
 * 账号服务实现：注册与登录（F01）。
 *
 * <p>注册只创建 DEVELOPER 角色；密码经 {@link PasswordUtil} 加盐哈希后落库，
 * 明文只在内存中出现，不写日志、不入库。
 *
 * <p>账号规则保持宽松：用户名和密码都不限制字符种类（纯数字、字母、中文、符号均可），
 * 用户名只要求非空且不超过数据库字段长度，密码只要求非空且不超过上限。
 */
public class AuthServiceImpl implements AuthService {

    /** 用户名最大长度，与 t_user.username 的 VARCHAR(32) 对应。 */
    private static final int USERNAME_MAX = 32;
    /** 密码最大长度，仅防止误输入超长内容；密码明文不落库，字符种类与最小长度均不限制。 */
    private static final int PASSWORD_MAX = 128;

    private final UserDao userDao;

    public AuthServiceImpl() {
        this(new JdbcUserDao());
    }

    public AuthServiceImpl(UserDao userDao) {
        this.userDao = Objects.requireNonNull(userDao, "userDao");
    }

    @Override
    public User register(String username, String rawPassword) {
        String name = validateUsername(username);
        validatePassword(rawPassword);
        if (userDao.existsByUsername(name)) {
            throw new BizException(409, "用户名已存在: " + name);
        }

        String salt = PasswordUtil.generateSalt();
        DeveloperUser user = new DeveloperUser();
        user.setUsername(name);
        user.setSalt(salt);
        user.setPasswordHash(PasswordUtil.hash(rawPassword, salt));
        user.setRole(Role.DEVELOPER);
        try {
            userDao.insert(user);
        } catch (DaoException e) {
            // 并发注册同名用户时唯一索引冲突，也按 409 返回
            if (isDuplicateKey(e)) {
                throw new BizException(409, "用户名已存在: " + name);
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

    /**
     * 校验用户名并返回去掉首尾空白后的结果。
     * 不限制字符种类（纯数字、中文、符号都可以），只要求非空且不超过数据库字段长度。
     */
    private static String validateUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new BizException(400, "用户名不能为空");
        }
        String name = username.trim();
        if (name.length() > USERNAME_MAX) {
            throw new BizException(400, "用户名长度不能超过 " + USERNAME_MAX + " 个字符");
        }
        return name;
    }

    /**
     * 校验密码：不限制字符种类（纯数字、字母、符号都可以），也不要求最小长度，
     * 只要求非空且不超过上限，避免误输入超长内容。
     */
    private static void validatePassword(String password) {
        if (password == null || password.isEmpty()) {
            throw new BizException(400, "密码不能为空");
        }
        if (password.length() > PASSWORD_MAX) {
            throw new BizException(400, "密码长度不能超过 " + PASSWORD_MAX + " 位");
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
