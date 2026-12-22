package com.minischeduler.client;

import com.minischeduler.util.DbUtil;
import com.minischeduler.util.ProtocolCodec;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.List;
import java.util.Map;

/**
 * 控制台客户端入口：连接服务端，循环读取一行用户命令并打印响应。
 *
 * <p>默认连接 127.0.0.1 与 db.yml 中的 server.port；也支持命令行参数指定
 * {@code ClientMain [host] [port]}。
 */
public class ClientMain {

    private ClientMain() {
    }

    public static void main(String[] args) {
        String host = args.length >= 1 ? args[0] : "127.0.0.1";
        int port = DbUtil.getServerPort();
        if (args.length >= 2) {
            try {
                port = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                System.out.println("端口参数不是整数，改用 db.yml 配置: " + args[1]);
            }
        }

        ServerConnection connection;
        try {
            connection = new ServerConnection(host, port);
        } catch (IOException e) {
            System.out.println("连接服务端 " + host + ":" + port + " 失败: " + e.getMessage());
            System.out.println("请确认服务端 ServerMain 已启动，且 db.yml 中 server.port 一致。");
            return;
        }

        System.out.println("已连接 MiniScheduler 服务端 " + host + ":" + port);
        System.out.println("输入 help 查看命令，quit 退出。");

        Charset consoleCharset = System.console() != null
                ? System.console().charset()
                : Charset.defaultCharset();
        try (ServerConnection conn = connection;
             BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, consoleCharset))) {
            while (true) {
                System.out.print("> ");
                System.out.flush();
                String line = reader.readLine();
                if (line == null) {
                    break;
                }
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                if ("quit".equalsIgnoreCase(trimmed) || "exit".equalsIgnoreCase(trimmed)) {
                    try {
                        conn.sendQuit();
                    } catch (IOException ignored) {
                        // 连接已断开也直接退出
                    }
                    break;
                }
                if ("help".equalsIgnoreCase(trimmed) || "?".equals(trimmed)) {
                    System.out.print(CommandLine.helpText());
                    continue;
                }

                ProtocolCodec.Request request;
                try {
                    request = CommandLine.parse(trimmed);
                } catch (IllegalArgumentException e) {
                    System.out.println("用法错误: " + e.getMessage());
                    continue;
                }
                try {
                    ProtocolCodec.Response response = conn.send(request);
                    printResponse(request.getCommand(), response);
                } catch (IOException e) {
                    System.out.println("与服务端的连接中断: " + e.getMessage());
                    break;
                }
            }
        } catch (IOException e) {
            System.out.println("客户端 IO 异常: " + e.getMessage());
        }
        System.out.println("已退出 MiniScheduler 客户端");
    }

    /** 按命令类型把响应打印成便于阅读的文本。 */
    private static void printResponse(String command, ProtocolCodec.Response response) {
        if (!response.isOk()) {
            System.out.println("ERR[" + response.getCode() + "] " + response.getMessage());
            return;
        }
        List<Map<String, String>> rows = response.getRows();
        switch (command) {
            case "PING" -> System.out.println("OK PONG");
            case "LOGIN" -> {
                Map<String, String> r = first(rows);
                System.out.println("OK 欢迎 " + get(r, "username") + "（"
                        + roleName(get(r, "role")) + "）");
            }
            case "REGISTER" -> {
                Map<String, String> r = first(rows);
                System.out.println("OK 注册成功，用户 #" + get(r, "userId") + " " + get(r, "username"));
            }
            case "LOGOUT" -> System.out.println("OK 已退出登录");
            case "WHOAMI" -> {
                Map<String, String> r = first(rows);
                System.out.println("OK 当前用户 " + get(r, "username")
                        + "（" + roleName(get(r, "role")) + "）");
            }
            case "TASK_ADD" -> {
                Map<String, String> r = first(rows);
                System.out.println("OK 任务#" + get(r, "taskId") + " 已创建，下次执行 "
                        + orNone(get(r, "nextRunTime")));
            }
            case "TASK_UPDATE" -> {
                Map<String, String> r = first(rows);
                System.out.println("OK 任务#" + get(r, "taskId") + " 已更新，下次执行 "
                        + orNone(get(r, "nextRunTime")));
            }
            case "TASK_ENABLE" -> {
                Map<String, String> r = first(rows);
                System.out.println("OK 任务#" + get(r, "taskId") + " 已启用，下次执行 "
                        + orNone(get(r, "nextRunTime")));
            }
            case "TASK_DISABLE" -> {
                Map<String, String> r = first(rows);
                System.out.println("OK 任务#" + get(r, "taskId") + " 已停用");
            }
            case "TASK_DELETE" -> {
                Map<String, String> r = first(rows);
                System.out.println("OK 任务#" + get(r, "taskId") + " 已删除");
            }
            case "TASK_RUN" -> {
                Map<String, String> r = first(rows);
                System.out.println("OK 已手动触发，执行记录 #" + get(r, "runId"));
            }
            case "TASK_LIST" -> {
                if (rows.isEmpty()) {
                    System.out.println("（没有任务）");
                    return;
                }
                for (Map<String, String> r : rows) {
                    StringBuilder sb = new StringBuilder();
                    sb.append(get(r, "id")).append("  ")
                            .append(get(r, "name")).append("  ")
                            .append(get(r, "type")).append("  ")
                            .append(get(r, "schedule")).append("  ")
                            .append("1".equals(get(r, "enabled")) ? "启用" : "停用")
                            .append("  下次 ").append(orNone(get(r, "nextRunTime")));
                    String fails = get(r, "consecutiveFails");
                    if (!"0".equals(fails) && !fails.isEmpty()) {
                        sb.append("  连续失败 ").append(fails);
                    }
                    System.out.println(sb);
                }
            }
            case "TASK_GET" -> printTaskDetail(first(rows));
            case "RUN_LIST" -> {
                if (rows.isEmpty()) {
                    System.out.println("（没有执行记录）");
                    return;
                }
                for (Map<String, String> r : rows) {
                    StringBuilder sb = new StringBuilder();
                    sb.append("#").append(get(r, "id")).append("  ")
                            .append(get(r, "status")).append("  来源 ")
                            .append(get(r, "triggerSource")).append("  第")
                            .append(get(r, "attemptNo")).append("次")
                            .append("  开始 ").append(orNone(get(r, "startTime")));
                    String duration = get(r, "durationMs");
                    if (!duration.isEmpty()) {
                        sb.append("  耗时 ").append(duration).append("ms");
                    }
                    String skip = get(r, "skipReason");
                    if (!skip.isEmpty()) {
                        sb.append("  原因 ").append(skip);
                    }
                    System.out.println(sb);
                }
            }
            case "RUN_GET" -> printRunDetail(first(rows));
            case "DEP_ADD" -> {
                Map<String, String> r = first(rows);
                System.out.println("OK 已添加依赖：任务#" + get(r, "taskId")
                        + " 依赖 #" + get(r, "prereqId"));
            }
            case "DEP_REMOVE" -> {
                Map<String, String> r = first(rows);
                System.out.println("OK 已移除依赖：任务#" + get(r, "taskId")
                        + " 不再依赖 #" + get(r, "prereqId"));
            }
            case "TAG_LIST" -> {
                if (rows.isEmpty()) {
                    System.out.println("（没有标签）");
                    return;
                }
                for (Map<String, String> r : rows) {
                    System.out.println(get(r, "id") + "  " + get(r, "name"));
                }
            }
            default -> printGeneric(rows);
        }
    }

    private static void printTaskDetail(Map<String, String> r) {
        System.out.println("任务#" + get(r, "id") + " " + get(r, "name"));
        System.out.println("  类型: " + get(r, "type") + "  参数: " + get(r, "params"));
        System.out.println("  触发方式: " + get(r, "triggerMode")
                + "  调度: " + (get(r, "scheduleType").isEmpty()
                ? "-"
                : get(r, "scheduleType") + " " + get(r, "scheduleExpr")));
        System.out.println("  优先级: " + get(r, "priority")
                + "  超时: " + get(r, "timeout") + "s"
                + "  重试: " + get(r, "retry") + " 次"
                + "  间隔: " + get(r, "retryInterval") + "s"
                + "  退避: " + ("1".equals(get(r, "backoff")) ? "指数" : "固定"));
        System.out.println("  告警阈值: " + get(r, "alertAfter")
                + "  静默期: " + get(r, "alertSilence") + "s");
        System.out.println("  状态: " + ("1".equals(get(r, "enabled")) ? "启用" : "停用")
                + "  下次执行: " + orNone(get(r, "nextRunTime"))
                + "  连续失败: " + get(r, "consecutiveFails")
                + "  最近告警: " + orNone(get(r, "lastAlertTime")));
        System.out.println("  标签: " + orNone(get(r, "tags"))
                + "  前置依赖: " + orNone(get(r, "deps")));
        System.out.println("  创建时间: " + get(r, "createdAt")
                + "  更新时间: " + get(r, "updatedAt"));
    }

    private static void printRunDetail(Map<String, String> r) {
        System.out.println("执行记录#" + get(r, "id") + "（任务#" + get(r, "taskId") + "）");
        System.out.println("  状态: " + get(r, "status")
                + "  来源: " + get(r, "triggerSource")
                + "  第 " + get(r, "attemptNo") + " 次尝试");
        System.out.println("  开始: " + orNone(get(r, "startTime"))
                + "  结束: " + orNone(get(r, "endTime"))
                + "  耗时: " + (get(r, "durationMs").isEmpty() ? "-" : get(r, "durationMs") + "ms")
                + "  退出码: " + orNone(get(r, "exitCode")));
        String skip = get(r, "skipReason");
        if (!skip.isEmpty()) {
            System.out.println("  跳过原因: " + skip);
        }
        String output = get(r, "output");
        if (!output.isEmpty()) {
            System.out.println("输出：");
            System.out.println(output);
        }
        String error = get(r, "errorMsg");
        if (!error.isEmpty()) {
            System.out.println("错误：" + error);
        }
    }

    private static void printGeneric(List<Map<String, String>> rows) {
        if (rows.isEmpty()) {
            System.out.println("OK");
            return;
        }
        for (Map<String, String> row : rows) {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> entry : row.entrySet()) {
                if (sb.length() > 0) {
                    sb.append("  ");
                }
                sb.append(entry.getKey()).append('=').append(entry.getValue());
            }
            System.out.println(sb);
        }
    }

    private static Map<String, String> first(List<Map<String, String>> rows) {
        return rows.isEmpty() ? Map.of() : rows.get(0);
    }

    private static String get(Map<String, String> row, String key) {
        String value = row.get(key);
        return value == null ? "" : value;
    }

    private static String orNone(String value) {
        return value == null || value.isEmpty() ? "-" : value;
    }

    private static String roleName(String role) {
        if ("ADMIN".equals(role)) {
            return "管理员";
        }
        if ("DEVELOPER".equals(role)) {
            return "开发者";
        }
        return role;
    }
}
