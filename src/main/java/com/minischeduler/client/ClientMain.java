package com.minischeduler.client;

import com.minischeduler.util.DbUtil;
import com.minischeduler.util.ProtocolCodec;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 控制台客户端入口：连接服务端，循环读取一行用户命令并打印响应。
 *
 * <p>默认连接 127.0.0.1 与 db.yml 中的 server.port；也支持命令行参数指定
 * {@code ClientMain [host] [port]}。
 *
 * <p>输出使用 ANSI 颜色美化（表头、状态、错误提示等），可通过环境变量 {@code NO_COLOR}
 * 或 JVM 参数 {@code -Dminischeduler.color=false} 关闭颜色。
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
                System.out.println(Ansi.yellow("端口参数不是整数，改用 db.yml 配置: " + args[1]));
            }
        }

        ServerConnection connection;
        try {
            connection = new ServerConnection(host, port);
        } catch (IOException e) {
            System.out.println(Ansi.red("连接服务端 " + host + ":" + port + " 失败: " + e.getMessage()));
            System.out.println(Ansi.gray("请确认服务端 ServerMain 已启动，且 db.yml 中 server.port 一致。"));
            return;
        }

        System.out.println(Ansi.boldGreen("已连接 MiniScheduler 服务端 " + host + ":" + port));
        System.out.println(Ansi.gray("输入 ") + Ansi.cyan("help") + Ansi.gray(" 查看命令，")
                + Ansi.cyan("quit") + Ansi.gray(" 退出。"));

        Charset consoleCharset = System.console() != null
                ? System.console().charset()
                : Charset.defaultCharset();
        try (ServerConnection conn = connection;
             BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, consoleCharset))) {
            while (true) {
                System.out.print(Ansi.boldCyan("> "));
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
                    List<String> tokens = CommandLine.tokenize(trimmed);
                    String head = tokens.isEmpty() ? "" : tokens.get(0).toLowerCase(Locale.ROOT);
                    // login / register 没写全参数时进入引导式输入，避免背参数格式
                    if (("login".equals(head) || "register".equals(head)) && tokens.size() <= 2) {
                        request = readAccountRequest(head, tokens, reader);
                        if (request == null) {
                            continue;
                        }
                    } else {
                        request = CommandLine.parse(trimmed);
                    }
                } catch (IllegalArgumentException e) {
                    System.out.println(Ansi.yellow("用法错误: " + e.getMessage()));
                    continue;
                }
                try {
                    ProtocolCodec.Response response = conn.send(request);
                    printResponse(request.getCommand(), response);
                } catch (IOException e) {
                    System.out.println(Ansi.red("与服务端的连接中断: " + e.getMessage()));
                    break;
                }
            }
        } catch (IOException e) {
            System.out.println(Ansi.red("客户端 IO 异常: " + e.getMessage()));
        }
        System.out.println(Ansi.gray("已退出 MiniScheduler 客户端"));
    }

    /**
     * 账号命令的引导式输入：login / register 后面没有写全用户名和密码时，分步提示输入。
     * 也支持只写用户名（login 用户名）再补密码；返回 null 表示用户直接回车取消。
     */
    private static ProtocolCodec.Request readAccountRequest(String cmd, List<String> tokens,
                                                           BufferedReader reader) throws IOException {
        boolean login = "login".equals(cmd);
        String action = login ? "登录" : "注册";
        String username;
        if (tokens.size() >= 2) {
            username = tokens.get(1);
        } else {
            System.out.print(Ansi.cyan("请输入用户名（直接回车取消）: "));
            System.out.flush();
            String line = reader.readLine();
            if (line == null || line.trim().isEmpty()) {
                System.out.println(Ansi.yellow("已取消" + action));
                return null;
            }
            username = line.trim();
        }
        System.out.print(Ansi.cyan("请输入密码（直接回车取消）: "));
        System.out.flush();
        String password = reader.readLine();
        if (password == null || password.isEmpty()) {
            System.out.println(Ansi.yellow("已取消" + action));
            return null;
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("username", username);
        params.put("password", password);
        return new ProtocolCodec.Request(login ? "LOGIN" : "REGISTER", params);
    }

    /** 按命令类型把响应打印成便于阅读的文本。 */
    private static void printResponse(String command, ProtocolCodec.Response response) {
        if (!response.isOk()) {
            System.out.println(Ansi.boldRed("ERR[" + response.getCode() + "]")
                    + " " + Ansi.red(response.getMessage()));
            return;
        }
        List<Map<String, String>> rows = response.getRows();
        switch (command) {
            case "PING" -> printOk(Ansi.green("PONG"));
            case "LOGIN" -> {
                Map<String, String> r = first(rows);
                printOk("欢迎 " + Ansi.boldCyan(get(r, "username")) + "（"
                        + roleName(get(r, "role")) + "）");
            }
            case "REGISTER" -> {
                Map<String, String> r = first(rows);
                printOk("注册成功，用户 #" + get(r, "userId") + " " + Ansi.boldCyan(get(r, "username")));
            }
            case "LOGOUT" -> printOk("已退出登录");
            case "WHOAMI" -> {
                Map<String, String> r = first(rows);
                printOk("当前用户 " + Ansi.boldCyan(get(r, "username"))
                        + "（" + roleName(get(r, "role")) + "）");
            }
            case "TASK_ADD" -> {
                Map<String, String> r = first(rows);
                printOk("任务#" + get(r, "taskId") + " 已创建，下次执行 "
                        + orNone(get(r, "nextRunTime")));
            }
            case "TASK_UPDATE" -> {
                Map<String, String> r = first(rows);
                printOk("任务#" + get(r, "taskId") + " 已更新，下次执行 "
                        + orNone(get(r, "nextRunTime")));
            }
            case "TASK_ENABLE" -> {
                Map<String, String> r = first(rows);
                printOk("任务#" + get(r, "taskId") + " 已启用，下次执行 "
                        + orNone(get(r, "nextRunTime")));
            }
            case "TASK_DISABLE" -> {
                Map<String, String> r = first(rows);
                printOk("任务#" + get(r, "taskId") + " 已停用");
            }
            case "TASK_DELETE" -> {
                Map<String, String> r = first(rows);
                printOk("任务#" + get(r, "taskId") + " 已删除");
            }
            case "TASK_RUN" -> {
                Map<String, String> r = first(rows);
                printOk("已手动触发，执行记录 #" + get(r, "runId"));
            }
            case "TASK_LIST" -> printTaskList(rows);
            case "TASK_GET" -> printTaskDetail(first(rows));
            case "RUN_LIST" -> printRunList(rows);
            case "RUN_GET" -> printRunDetail(first(rows));
            case "DEP_ADD" -> {
                Map<String, String> r = first(rows);
                printOk("已添加依赖：任务#" + get(r, "taskId")
                        + " 依赖 #" + get(r, "prereqId"));
            }
            case "DEP_REMOVE" -> {
                Map<String, String> r = first(rows);
                printOk("已移除依赖：任务#" + get(r, "taskId")
                        + " 不再依赖 #" + get(r, "prereqId"));
            }
            case "TAG_LIST" -> printTagList(rows);
            default -> printGeneric(rows);
        }
    }

    /** 任务列表：每个任务一张卡片（标题 + 等宽标签字段），状态与失败次数带颜色。 */
    private static void printTaskList(List<Map<String, String>> rows) {
        if (rows.isEmpty()) {
            System.out.println(Ansi.gray("（没有任务）"));
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, String> r = rows.get(i);
            String fails = get(r, "consecutiveFails");
            boolean hasFails = !fails.isEmpty() && !"0".equals(fails);
            boolean enabled = "1".equals(get(r, "enabled"));
            String header = Ansi.gray("#" + get(r, "id")) + "  " + Ansi.bold(get(r, "name"))
                    + "  " + Ansi.cyan("[" + get(r, "type") + "]");
            List<String[]> fields = new ArrayList<>();
            fields.add(row("调度", orNone(get(r, "schedule"))));
            fields.add(row("状态", enabled ? Ansi.green("启用") : Ansi.gray("停用")));
            fields.add(row("下次", orNone(get(r, "nextRunTime"))));
            fields.add(row("失败", hasFails ? Ansi.red(fails) : "-"));
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(CardRenderer.card(header, fields));
        }
        System.out.print(sb);
    }

    /** 执行记录列表：每条记录一张卡片，状态带颜色。 */
    private static void printRunList(List<Map<String, String>> rows) {
        if (rows.isEmpty()) {
            System.out.println(Ansi.gray("（没有执行记录）"));
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, String> r = rows.get(i);
            String duration = get(r, "durationMs");
            String skip = get(r, "skipReason");
            String header = Ansi.gray("#" + get(r, "id")) + "  " + colorRunStatus(get(r, "status"));
            List<String[]> fields = new ArrayList<>();
            fields.add(row("来源", get(r, "triggerSource")));
            fields.add(row("尝试", "第 " + get(r, "attemptNo") + " 次"));
            fields.add(row("开始", orNone(get(r, "startTime"))));
            fields.add(row("耗时", duration.isEmpty() ? "-" : duration + "ms"));
            if (!skip.isEmpty()) {
                fields.add(row("跳过", Ansi.gray(skip)));
            }
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(CardRenderer.card(header, fields));
        }
        System.out.print(sb);
    }

    /** 标签列表：ID 列纯 ASCII 补齐，标签名从同一列开始。 */
    private static void printTagList(List<Map<String, String>> rows) {
        if (rows.isEmpty()) {
            System.out.println(Ansi.gray("（没有标签）"));
            return;
        }
        List<String[]> data = new ArrayList<>();
        for (Map<String, String> r : rows) {
            data.add(new String[]{"#" + get(r, "id"), Ansi.cyan(get(r, "name"))});
        }
        System.out.println(Ansi.boldCyan("全部标签"));
        System.out.print(CardRenderer.columns(data));
    }

    /** 任务详情：标题 + 字段卡片，标签统一 2 个中文字，值列对齐。 */
    private static void printTaskDetail(Map<String, String> r) {
        System.out.println(Ansi.boldCyan("任务 #" + get(r, "id") + " · " + get(r, "name")));
        boolean enabled = "1".equals(get(r, "enabled"));
        String fails = get(r, "consecutiveFails");
        boolean hasFails = !fails.isEmpty() && !"0".equals(fails);
        String schedule = get(r, "scheduleType").isEmpty()
                ? "-"
                : get(r, "scheduleType") + " " + get(r, "scheduleExpr");

        List<String[]> data = new ArrayList<>();
        data.add(row("类型", Ansi.cyan(get(r, "type"))));
        data.add(row("参数", get(r, "params")));
        data.add(row("触发", get(r, "triggerMode")));
        data.add(row("调度", schedule));
        data.add(row("级别", colorPriority(get(r, "priority"))));
        data.add(row("超时", get(r, "timeout") + "s"));
        data.add(row("重试", get(r, "retry") + " 次，间隔 " + get(r, "retryInterval") + "s，退避: "
                + ("1".equals(get(r, "backoff")) ? "指数" : "固定")));
        data.add(row("告警", "连续失败 " + get(r, "alertAfter") + " 次，静默 " + get(r, "alertSilence") + "s"));
        data.add(row("状态", enabled ? Ansi.green("启用") : Ansi.gray("停用")));
        data.add(row("下次", orNone(get(r, "nextRunTime"))));
        data.add(row("失败", hasFails ? Ansi.red(fails) : "0"));
        data.add(row("上次", orNone(get(r, "lastAlertTime"))));
        data.add(row("标签", orNone(get(r, "tags"))));
        data.add(row("依赖", orNone(get(r, "deps"))));
        data.add(row("创建", get(r, "createdAt")));
        data.add(row("更新", get(r, "updatedAt")));
        System.out.print(CardRenderer.fields(data));
    }

    /** 执行记录详情：标题 + 字段卡片 + 输出/错误块。 */
    private static void printRunDetail(Map<String, String> r) {
        System.out.println(Ansi.boldCyan("执行记录 #" + get(r, "id"))
                + Ansi.gray("（任务 #" + get(r, "taskId") + "）"));
        String duration = get(r, "durationMs");
        List<String[]> data = new ArrayList<>();
        data.add(row("状态", colorRunStatus(get(r, "status"))));
        data.add(row("来源", get(r, "triggerSource")));
        data.add(row("尝试", "第 " + get(r, "attemptNo") + " 次"));
        data.add(row("开始", orNone(get(r, "startTime"))));
        data.add(row("结束", orNone(get(r, "endTime"))));
        data.add(row("耗时", duration.isEmpty() ? "-" : duration + "ms"));
        data.add(row("退出", orNone(get(r, "exitCode"))));
        String skip = get(r, "skipReason");
        if (!skip.isEmpty()) {
            data.add(row("跳过", Ansi.gray(skip)));
        }
        System.out.print(CardRenderer.fields(data));

        String output = get(r, "output");
        if (!output.isEmpty()) {
            System.out.println(Ansi.cyan("输出："));
            System.out.println(output);
        }
        String error = get(r, "errorMsg");
        if (!error.isEmpty()) {
            System.out.println(Ansi.red("错误：") + Ansi.red(error));
        }
    }

    private static void printGeneric(List<Map<String, String>> rows) {
        if (rows.isEmpty()) {
            System.out.println(Ansi.green("OK"));
            return;
        }
        for (Map<String, String> row : rows) {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> entry : row.entrySet()) {
                if (sb.length() > 0) {
                    sb.append("  ");
                }
                sb.append(Ansi.gray(entry.getKey())).append('=').append(entry.getValue());
            }
            System.out.println(sb);
        }
    }

    /** 输出统一风格的 OK 提示。 */
    private static void printOk(String message) {
        System.out.println(Ansi.green("OK") + " " + message);
    }

    /** 两列表格的“字段名 + 值”行，字段名用灰色区分。 */
    private static String[] row(String label, String value) {
        return new String[]{Ansi.gray(label), value};
    }

    /** 执行状态着色：成功绿、失败红、超时黄、运行中青、跳过灰。 */
    private static String colorRunStatus(String status) {
        return switch (status) {
            case "SUCCESS" -> Ansi.green(status);
            case "FAILED", "REJECTED" -> Ansi.red(status);
            case "TIMEOUT" -> Ansi.yellow(status);
            case "RUNNING" -> Ansi.cyan(status);
            case "SKIPPED" -> Ansi.gray(status);
            default -> status;
        };
    }

    /** 优先级着色：高黄、低灰、普通默认。 */
    private static String colorPriority(String priority) {
        return switch (priority) {
            case "HIGH" -> Ansi.yellow(priority);
            case "LOW" -> Ansi.gray(priority);
            default -> priority;
        };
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
