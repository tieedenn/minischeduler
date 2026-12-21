package com.minischeduler.util;

import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;

/**
 * 数据库连接与配置工具：启动时读取 classpath 根目录的 db.yml（YAML 格式），
 * 对外提供 Connection 与端口读取。
 *
 * <p>db.yml 不提交到 Git，首次使用请把 db.example.yml 复制为 db.yml
 * 并填写本机 MySQL 的账号密码。YAML 解析使用 SnakeYAML 2.x（lib/snakeyaml-2.7.jar）。
 */
public final class DbUtil {

    private static final String CONFIG_FILE = "db.yml";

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

    /** 获取一个新的数据库连接；调用方负责用 try-with-resources 关闭。 */
    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(URL, USERNAME, PASSWORD);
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
