package com.minischeduler.service;

import com.minischeduler.model.User;

/**
 * 账号服务：注册与登录。
 *
 * <p>密码明文只在本层内存中出现，落库的只有随机盐与 SHA-256 摘要。
 */
public interface AuthService {

    /**
     * 注册新用户，只创建 DEVELOPER 角色（管理员由建表脚本预置）。
     *
     * <p>完成用户名格式与查重、密码强度校验，生成随机盐并计算密码哈希后入库。
     *
     * @param username    登录名
     * @param rawPassword 明文密码
     * @return 已落库的用户对象（含数据库生成的 id）
     * @throws com.minischeduler.exception.BizException 参数不合法（400）或用户名已存在（409）
     */
    User register(String username, String rawPassword);

    /**
     * 校验用户名与密码，成功返回用户对象（作为后续会话的操作者）。
     *
     * @param username    登录名
     * @param rawPassword 明文密码
     * @return 登录成功的用户对象
     * @throws com.minischeduler.exception.BizException 用户不存在或密码错误（401）
     */
    User login(String username, String rawPassword);
}
