package com.minischeduler.util;

import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * 数据库连接工具：启动时读取 classpath 根目录的 db.properties，
 * 对外提供 Connection 与配置项读取。
 *
 * <p>db.properties 不提交到 Git，首次使用请把 db.properties.example 复制为 db.properties
 * 并填写本机 MySQL 的账号密码。
 */
public final class DbUtil {

    private static final String CONFIG_FILE = "db.properties";
    private static final Properties PROPS = new Properties();

    static {
        try (InputStream in = DbUtil.class.getClassLoader().getResourceAsStream(CONFIG_FILE)) {
            if (in == null) {
                throw new IllegalStateException(
                        "在 classpath 根目录找不到 " + CONFIG_FILE
                                + "，请先把 src/main/resources/db.properties.example 复制为 db.properties 并填写配置");
            }
            PROPS.load(in);
        } catch (IOException e) {
            throw new IllegalStateException("读取 " + CONFIG_FILE + " 失败", e);
        }
    }

    private DbUtil() {
    }

    /** 获取一个新的数据库连接；调用方负责用 try-with-resources 关闭。 */
    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(
                PROPS.getProperty("url"),
                PROPS.getProperty("username"),
                PROPS.getProperty("password"));
    }

    /** 读取配置项，不存在时返回 null。 */
    public static String getProperty(String key) {
        return PROPS.getProperty(key);
    }

    /** 读取服务端监听端口，默认 9000。 */
    public static int getServerPort() {
        String value = PROPS.getProperty("server.port", "9000").trim();
        return Integer.parseInt(value);
    }
}
