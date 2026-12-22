package com.minischeduler.server;

import com.minischeduler.exception.BizException;
import com.minischeduler.model.User;

/**
 * 一条客户端连接对应的会话状态：保存当前登录用户。
 *
 * <p>每个 ClientHandler 独占一个 Session，单连接内请求按顺序处理；
 * 不同连接各自独立会话，同一账号可以在多个连接同时在线。
 */
public class Session {

    private User currentUser;

    /** 当前登录用户；未登录时为 null。 */
    public User getUser() {
        return currentUser;
    }

    public void setUser(User user) {
        this.currentUser = user;
    }

    public boolean isLoggedIn() {
        return currentUser != null;
    }

    /** 登出：清除当前会话用户。 */
    public void clear() {
        this.currentUser = null;
    }

    /**
     * 要求当前连接已登录，否则抛 401。
     *
     * @return 当前登录用户
     */
    public User requireLogin() {
        if (currentUser == null) {
            throw new BizException(401, "未登录，请先执行 LOGIN");
        }
        return currentUser;
    }
}
