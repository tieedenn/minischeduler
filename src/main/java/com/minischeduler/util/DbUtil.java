package com.minischeduler.util;

import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 数据库连接与配置工具：启动时读取 classpath 根目录的 db.yml（YAML 格式），
 * 对外提供 Connection 与端口读取。
 *
 * <p>db.yml 不提交到 Git，首次使用请把 db.example.yml 复制为 db.yml
 * 并填写本机 MySQL 的账号密码。YAML 解析使用 SnakeYAML 2.x（lib/snakeyaml-2.7.jar）。
 */
public final class DbUtil {

    private static final String CONFIG_FILE = "db.yml";

    /**
     * 当前线程正在使用的“事务连接”。
     * <p>不在事务中时为 null；在 {@link #inTransaction(Supplier)} 内时指向本次事务的唯一 Connection。
     * 这样同一线程里的多个 DAO 调用会自动共用同一个连接，从而落在同一个事务里。
     */
    private static final ThreadLocal<Connection> TX_CONNECTION = new ThreadLocal<>();

    // 配置只需读取一次：放在静态常量里，类加载时由下面的 static 块赋值
    private static final String URL;
    private static final String USERNAME;
    private static final String PASSWORD;
    private static final int SERVER_PORT;

    /**
     * 类加载时执行且只执行一次：读取 db.yml，解析 YAML 并校验必填项。
     * 任何配置问题都在这里立刻抛出带中文说明的 IllegalStateException，避免运行到一半才报错。
     */
    static {
        try (InputStream in = DbUtil.class.getClassLoader().getResourceAsStream(CONFIG_FILE)) {
            if (in == null) {
                throw new IllegalStateException(
                        "在 classpath 根目录找不到 " + CONFIG_FILE
                                + "，请先把 src/main/resources/db.example.yml 复制为 db.yml 并填写配置");
            }
            Object loaded = new Yaml().load(new InputStreamReader(in, StandardCharsets.UTF_8));
            if (!(loaded instanceof Map<?, ?> root)) {
                throw new IllegalStateException(CONFIG_FILE + " 格式错误：顶层应为 database 与 server 两段");
            }
            Map<?, ?> database = requireSection(root, "database");
            Map<?, ?> server = requireSection(root, "server");

            URL = requireText(database, "url", "database.url");
            USERNAME = requireText(database, "username", "database.username");
            PASSWORD = requireText(database, "password", "database.password");
            SERVER_PORT = parsePort(server.get("port"));
        } catch (IOException e) {
            throw new IllegalStateException("读取 " + CONFIG_FILE + " 失败", e);
        }
    }

    private DbUtil() {
    }

    /**
     * 获取数据库连接；调用方负责用 try-with-resources 关闭。
     *
     * <p>如果当前线程正处于 {@link #inTransaction(Supplier)} 事务中，返回的是事务连接的代理：
     * DAO 里的 try-with-resources 调用 close() 不会真正关闭连接，而是留给事务方法统一提交/回滚并关闭。
     */
    public static Connection getConnection() throws SQLException {
        Connection tx = TX_CONNECTION.get();
        if (tx != null) {
            return nonClosingProxy(tx);
        }
        return DriverManager.getConnection(URL, USERNAME, PASSWORD);
    }

    /**
     * 在一个数据库事务中执行 action：成功则 commit，抛任何异常则 rollback。
     *
     * <p>事务期间同一线程通过 {@link #getConnection()} 拿到的都是同一个连接，
     * 因此 DAO 实现无需修改就能参与同一个事务。支持嵌套调用：已在事务中时直接加入外层事务。
     *
     * @param action 事务内要执行的代码
     * @param <T>    返回值类型
     * @return action 的返回值
     */
    public static <T> T inTransaction(Supplier<T> action) {
        if (TX_CONNECTION.get() != null) {
            // 已在外层事务中：直接执行，由外层统一提交或回滚
            return action.get();
        }
        Connection conn = null;
        try {
            conn = DriverManager.getConnection(URL, USERNAME, PASSWORD);
            conn.setAutoCommit(false);
            TX_CONNECTION.set(conn);
            T result = action.get();
            conn.commit();
            return result;
        } catch (SQLException e) {
            rollbackQuietly(conn);
            throw new IllegalStateException("数据库事务执行失败", e);
        } catch (RuntimeException e) {
            rollbackQuietly(conn);
            throw e;
        } finally {
            TX_CONNECTION.remove();
            closeQuietly(conn);
        }
    }

    /** 回滚事务，失败只打印错误不覆盖原始异常。 */
    private static void rollbackQuietly(Connection conn) {
        if (conn == null) {
            return;
        }
        try {
            conn.rollback();
        } catch (SQLException e) {
            System.err.println("事务回滚失败: " + e.getMessage());
        }
    }

    /** 关闭连接，忽略关闭异常。 */
    private static void closeQuietly(Connection conn) {
        if (conn == null) {
            return;
        }
        try {
            conn.close();
        } catch (SQLException e) {
            System.err.println("关闭事务连接失败: " + e.getMessage());
        }
    }

    /**
     * 生成一个“close() 不关闭底层连接”的 Connection 代理，其余方法全部原样转发。
     * 用于让事务中的 DAO 仍然可以写 try-with-resources，而不会提前把共享连接关掉。
     */
    private static Connection nonClosingProxy(Connection target) {
        return (Connection) Proxy.newProxyInstance(
                DbUtil.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    if ("close".equals(method.getName())) {
                        return null;    // 事务连接由 inTransaction 统一关闭
                    }
                    try {
                        return method.invoke(target, args);
                    } catch (InvocationTargetException e) {
                        throw e.getTargetException();   // 把 JDBC 抛出的原始异常原样抛回
                    }
                });
    }

    /** 服务端监听端口，未配置时默认 9000。 */
    public static int getServerPort() {
        return SERVER_PORT;
    }

    /** 取出 YAML 中的一段配置（如 database、server），必须存在且是键值映射。 */
    private static Map<?, ?> requireSection(Map<?, ?> root, String name) {
        Object section = root.get(name);
        if (!(section instanceof Map<?, ?> map)) {
            throw new IllegalStateException(CONFIG_FILE + " 缺少配置段：" + name);
        }
        return map;
    }

    /** 取出必填的文本配置项：null 或空白字符串都视为缺失；返回值去掉首尾空格。 */
    private static String requireText(Map<?, ?> section, String key, String fullKey) {
        Object value = section.get(key);
        if (value == null || String.valueOf(value).isBlank()) {
            throw new IllegalStateException(CONFIG_FILE + " 缺少配置项：" + fullKey);
        }
        return String.valueOf(value).trim();
    }

    /** 解析 server.port：未配置时默认 9000；支持数字或数字字符串，非法值直接报错。 */
    private static int parsePort(Object value) {
        if (value == null) {
            return 9000;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException(CONFIG_FILE + " 的 server.port 不是合法整数：" + value, e);
        }
    }
}
