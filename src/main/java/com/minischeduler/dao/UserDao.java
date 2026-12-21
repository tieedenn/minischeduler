package com.minischeduler.dao;

import com.minischeduler.model.User;

/**
 * 用户表 t_user 的数据访问接口。
 *
 * <p>接口只声明“上层需要什么数据操作”，具体 SQL 与 JDBC 细节由
 * {@code com.minischeduler.dao.jdbc.JdbcUserDao} 实现。
 */
public interface UserDao {

    /**
     * 插入一个新用户。
     *
     * @param user 待插入的用户（username、passwordHash、salt、role 必填）
     * @return 数据库生成的自增主键 id，同时回填到 user.id
     */
    long insert(User user);

    /**
     * 按主键查询用户。
     *
     * @param id 用户 id
     * @return 用户对象（ADMIN 返回 AdminUser，DEVELOPER 返回 DeveloperUser）；不存在返回 null
     */
    User findById(long id);

    /**
     * 按用户名查询用户，登录时使用。
     *
     * @param username 用户名
     * @return 用户对象；不存在返回 null
     */
    User findByUsername(String username);

    /**
     * 判断用户名是否已被占用，注册查重时使用。
     *
     * @param username 用户名
     * @return 已存在返回 true，否则返回 false
     */
    boolean existsByUsername(String username);
}
