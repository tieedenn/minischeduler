package com.minischeduler.client;

import com.minischeduler.util.ProtocolCodec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 控制台命令解析器：把用户输入的友好命令转换成协议请求（规格书第 6 章）。
 *
 * <p>支持的命令示例：
 * <pre>
 * login admin admin123
 * task add --name 每日备份 --type SHELL --cmd "echo backup done" --schedule "DAILY 02:30" --timeout 30 --retry 2 --tag backup
 * task list [--tag backup] [--enabled 1|0] [--all]
 * task update 1 --timeout 60 --tag daily
 * task enable 1 / task disable 1 / task delete 1 / task run 1
 * task get 1
 * run list 1 [--limit 5]
 * run show 12
 * dep add 1 2 / dep remove 1 2
 * tag list
 * </pre>
 * 参数值可以用双引号或单引号包住，以保留其中的空格。
 */
public final class CommandLine {

    private static final Pattern ONCE_PATTERN =
            Pattern.compile("^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}$");
    private static final Pattern DAILY_PATTERN =
            Pattern.compile("^\\d{1,2}:\\d{2}(:\\d{2})?$");

    private CommandLine() {
    }

    /**
     * 解析一行控制台输入。help / quit 由 ClientMain 在调用前自行处理。
     *
     * @throws IllegalArgumentException 命令或选项格式错误（客户端本地错误，不发送给服务端）
     */
    public static ProtocolCodec.Request parse(String line) {
        List<String> tokens = tokenize(line);
        if (tokens.isEmpty()) {
            throw new IllegalArgumentException("命令不能为空");
        }
        String cmd = tokens.get(0).toLowerCase(Locale.ROOT);
        switch (cmd) {
            case "ping":
                return new ProtocolCodec.Request("PING", Map.of());
            case "whoami":
                return new ProtocolCodec.Request("WHOAMI", Map.of());
            case "logout":
                return new ProtocolCodec.Request("LOGOUT", Map.of());
            case "login":
                requireArgs(tokens, 3, "login <username> <password>");
                return request("LOGIN", "username", tokens.get(1), "password", tokens.get(2));
            case "register":
                requireArgs(tokens, 3, "register <username> <password>");
                return request("REGISTER", "username", tokens.get(1), "password", tokens.get(2));
            case "task":
                return parseTask(tokens);
            case "run":
                return parseRun(tokens);
            case "dep":
                return parseDep(tokens);
            case "tag":
                if (tokens.size() >= 2 && "list".equalsIgnoreCase(tokens.get(1))) {
                    return new ProtocolCodec.Request("TAG_LIST", Map.of());
                }
                throw new IllegalArgumentException("用法: tag list");
            default:
                throw new IllegalArgumentException("未知命令: " + tokens.get(0) + "（输入 help 查看命令列表）");
        }
    }

    /* ===================== task 子命令 ===================== */

    private static ProtocolCodec.Request parseTask(List<String> tokens) {
        if (tokens.size() < 2) {
            throw new IllegalArgumentException("用法: task <add|update|list|get|enable|disable|delete|run> ...");
        }
        String sub = tokens.get(1).toLowerCase(Locale.ROOT);
        switch (sub) {
            case "add": {
                Map<String, String> params = parseTaskOptions(tokens, 2);
                return new ProtocolCodec.Request("TASK_ADD", params);
            }
            case "update": {
                requireArgs(tokens, 3, "task update <id> [选项...]");
                Map<String, String> params = parseTaskOptions(tokens, 3);
                params.put("id", tokens.get(2));
                return new ProtocolCodec.Request("TASK_UPDATE", params);
            }
            case "list": {
                Map<String, String> params = parseListOptions(tokens, 2);
                return new ProtocolCodec.Request("TASK_LIST", params);
            }
            case "get":
            case "show": {
                requireArgs(tokens, 3, "task get <id>");
                return request("TASK_GET", "id", tokens.get(2));
            }
            case "enable": {
                requireArgs(tokens, 3, "task enable <id>");
                return request("TASK_ENABLE", "id", tokens.get(2));
            }
            case "disable": {
                requireArgs(tokens, 3, "task disable <id>");
                return request("TASK_DISABLE", "id", tokens.get(2));
            }
            case "delete": {
                requireArgs(tokens, 3, "task delete <id>");
                return request("TASK_DELETE", "id", tokens.get(2));
            }
            case "run": {
                requireArgs(tokens, 3, "task run <id>");
                return request("TASK_RUN", "id", tokens.get(2));
            }
            default:
                throw new IllegalArgumentException("未知 task 子命令: " + sub);
        }
    }

    /** 解析 TASK_ADD / TASK_UPDATE 的 --选项。 */
    private static Map<String, String> parseTaskOptions(List<String> tokens, int start) {
        Map<String, String> params = new LinkedHashMap<>();
        List<String> tags = new ArrayList<>();
        List<String> deps = new ArrayList<>();
        int i = start;
        while (i < tokens.size()) {
            String opt = tokens.get(i).toLowerCase(Locale.ROOT);
            switch (opt) {
                case "--name" -> params.put("name", value(tokens, i++, opt));
                case "--type" -> params.put("type", value(tokens, i++, opt));
                case "--params", "--cmd", "--url", "--builtin" ->
                        params.put("params", value(tokens, i++, opt));
                case "--trigger-mode", "--triggermode" ->
                        params.put("triggerMode", value(tokens, i++, opt));
                case "--schedule-type", "--scheduletype" ->
                        params.put("scheduleType", value(tokens, i++, opt));
                case "--schedule-expr", "--scheduleexpr" ->
                        params.put("scheduleExpr", value(tokens, i++, opt));
                case "--schedule" -> {
                    String raw = value(tokens, i++, opt);
                    parseSchedule(raw, params);
                }
                case "--priority" -> params.put("priority", value(tokens, i++, opt));
                case "--timeout" -> params.put("timeout", value(tokens, i++, opt));
                case "--retry" -> params.put("retry", value(tokens, i++, opt));
                case "--retry-interval", "--retryinterval" ->
                        params.put("retryInterval", value(tokens, i++, opt));
                case "--backoff" -> params.put("backoff", value(tokens, i++, opt));
                case "--alert-after", "--alertafter" ->
                        params.put("alertAfter", value(tokens, i++, opt));
                case "--alert-silence", "--alertsilence" ->
                        params.put("alertSilence", value(tokens, i++, opt));
                case "--tag", "--tags" -> {
                    tags.add(value(tokens, i++, opt));
                }
                case "--dep", "--deps" -> {
                    deps.add(value(tokens, i++, opt));
                }
                default -> throw new IllegalArgumentException("未知选项: " + tokens.get(i));
            }
            i++;
        }
        if (!tags.isEmpty()) {
            params.put("tags", String.join(",", tags));
        }
        if (!deps.isEmpty()) {
            params.put("deps", String.join(",", deps));
        }
        return params;
    }

    /**
     * 解析 --schedule 的简写：
     * "DAILY 02:30"、"FIXED_RATE 30"、"CRON *&#47;5 * * * *"、"ONCE 2026-12-31 23:59:00"，
     * 也支持直接写 "02:30"、"30"、"2026-12-31 23:59:00" 自动推断类型，或写 "DEPENDENT"。
     */
    private static void parseSchedule(String raw, Map<String, String> params) {
        String value = raw.trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("--schedule 不能为空");
        }
        if ("DEPENDENT".equalsIgnoreCase(value)) {
            params.put("triggerMode", "DEPENDENT");
            return;
        }
        String upper = value.toUpperCase(Locale.ROOT);
        for (String type : List.of("ONCE", "FIXED_RATE", "DAILY", "CRON")) {
            if (upper.startsWith(type + " ")) {
                params.put("scheduleType", type);
                params.put("scheduleExpr", value.substring(type.length() + 1).trim());
                return;
            }
        }
        if (ONCE_PATTERN.matcher(value).matches()) {
            params.put("scheduleType", "ONCE");
        } else if (DAILY_PATTERN.matcher(value).matches()) {
            params.put("scheduleType", "DAILY");
        } else if (value.matches("^\\d+$")) {
            params.put("scheduleType", "FIXED_RATE");
        } else if (value.split("\\s+").length == 5) {
            params.put("scheduleType", "CRON");
        } else {
            throw new IllegalArgumentException(
                    "--schedule 格式无法识别，应为 \"DAILY 02:30\"、\"FIXED_RATE 30\"、\"CRON 分 时 日 月 周\" 或 \"ONCE yyyy-MM-dd HH:mm:ss\"");
        }
        params.put("scheduleExpr", value);
    }

    /** 解析 TASK_LIST 的过滤选项。 */
    private static Map<String, String> parseListOptions(List<String> tokens, int start) {
        Map<String, String> params = new LinkedHashMap<>();
        int i = start;
        while (i < tokens.size()) {
            String opt = tokens.get(i).toLowerCase(Locale.ROOT);
            switch (opt) {
                case "--tag" -> params.put("tag", value(tokens, i++, opt));
                case "--enabled" -> params.put("enabled", value(tokens, i++, opt));
                case "--all" -> {params.put("all", "1");}
                default -> throw new IllegalArgumentException("未知选项: " + tokens.get(i));
            }
            i++;
        }
        return params;
    }

    /* ===================== run / dep 子命令 ===================== */

    private static ProtocolCodec.Request parseRun(List<String> tokens) {
        if (tokens.size() < 3) {
            throw new IllegalArgumentException("用法: run list <taskId> [--limit N] 或 run show <runId>");
        }
        String sub = tokens.get(1).toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list": {
                Map<String, String> params = new LinkedHashMap<>();
                params.put("taskId", tokens.get(2));
                int i = 3;
                while (i < tokens.size()) {
                    String opt = tokens.get(i).toLowerCase(Locale.ROOT);
                    if ("--limit".equals(opt)) {
                        params.put("limit", value(tokens, i++, opt));
                    } else {
                        throw new IllegalArgumentException("未知选项: " + tokens.get(i));
                    }
                    i++;
                }
                return new ProtocolCodec.Request("RUN_LIST", params);
            }
            case "show":
            case "get":
                return request("RUN_GET", "runId", tokens.get(2));
            default:
                throw new IllegalArgumentException("未知 run 子命令: " + sub);
        }
    }

    private static ProtocolCodec.Request parseDep(List<String> tokens) {
        requireArgs(tokens, 4, "dep <add|remove> <taskId> <prereqId>");
        String sub = tokens.get(1).toLowerCase(Locale.ROOT);
        String command = switch (sub) {
            case "add" -> "DEP_ADD";
            case "remove" -> "DEP_REMOVE";
            default -> throw new IllegalArgumentException("未知 dep 子命令: " + sub);
        };
        Map<String, String> params = new LinkedHashMap<>();
        params.put("taskId", tokens.get(2));
        params.put("prereqId", tokens.get(3));
        return new ProtocolCodec.Request(command, params);
    }

    /* ===================== 通用辅助 ===================== */

    private static ProtocolCodec.Request request(String command, String... keyValues) {
        Map<String, String> params = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            params.put(keyValues[i], keyValues[i + 1]);
        }
        return new ProtocolCodec.Request(command, params);
    }

    private static void requireArgs(List<String> tokens, int expected, String usage) {
        if (tokens.size() < expected) {
            throw new IllegalArgumentException("参数不足，用法: " + usage);
        }
    }

    /** 读取第 i 个选项后面的值，并把下标推进到值的位置（调用方随后再 i++）。 */
    private static String value(List<String> tokens, int i, String option) {
        if (i + 1 >= tokens.size()) {
            throw new IllegalArgumentException("选项 " + option + " 缺少参数值");
        }
        return tokens.get(i + 1);
    }

    /** 按空白切分命令行，支持单引号与双引号包裹的值。 */
    static List<String> tokenize(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuote = false;
        char quoteChar = 0;
        boolean started = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuote) {
                if (c == quoteChar) {
                    inQuote = false;
                } else {
                    current.append(c);
                }
            } else if (c == '"' || c == '\'') {
                inQuote = true;
                quoteChar = c;
                started = true;
            } else if (Character.isWhitespace(c)) {
                if (started) {
                    tokens.add(current.toString());
                    current.setLength(0);
                    started = false;
                }
            } else {
                current.append(c);
                started = true;
            }
        }
        if (inQuote) {
            throw new IllegalArgumentException("引号未闭合");
        }
        if (started) {
            tokens.add(current.toString());
        }
        return tokens;
    }

    /** 控制台帮助文本：命令与选项两列（第一列纯 ASCII 补齐），标题与示例带颜色。 */
    public static String helpText() {
        StringBuilder sb = new StringBuilder();
        sb.append(Ansi.boldCyan("可用命令")).append('\n');
        sb.append(CardRenderer.columns(List.of(
                new String[]{"register", "注册新用户（只能注册开发者）"},
                new String[]{"login", "登录（按提示输入账号密码）"},
                new String[]{"logout", "退出登录"},
                new String[]{"whoami", "查看当前用户"},
                new String[]{"ping", "测试连接"},
                new String[]{"task add", "新建任务（后接任务选项）"},
                new String[]{"task update <id>", "修改任务（只改提供的选项）"},
                new String[]{"task list", "查看任务列表，可加 --tag X / --enabled 1|0 / --all"},
                new String[]{"task get <id>", "查看任务详情（含标签与依赖）"},
                new String[]{"task enable <id>", "启用任务"},
                new String[]{"task disable <id>", "停用任务"},
                new String[]{"task delete <id>", "删除任务"},
                new String[]{"task run <id>", "手动立即执行一次"},
                new String[]{"run list <taskId>", "查看任务最近执行记录，可加 --limit N"},
                new String[]{"run show <runId>", "查看单条执行记录详情"},
                new String[]{"dep add <taskId> <prereqId>", "添加前置依赖"},
                new String[]{"dep remove <taskId> <prereqId>", "移除前置依赖"},
                new String[]{"tag list", "查看全部标签"},
                new String[]{"help", "显示本帮助"},
                new String[]{"quit", "退出客户端"})));
        sb.append('\n').append(Ansi.gray("说明：")).append("register / login 不写参数时按提示依次输入（直接回车取消），\n")
                .append("      也可一行写完，如 ").append(Ansi.cyan("login admin admin123")).append("。\n\n");
        sb.append(Ansi.boldCyan("任务选项")).append('\n');
        sb.append(CardRenderer.columns(List.of(
                new String[]{"--name", "任务名称"},
                new String[]{"--type", "任务类型：SHELL / HTTP / BUILTIN"},
                new String[]{"--cmd", "SHELL 命令（params 的简写）"},
                new String[]{"--url", "HTTP 地址（params 的简写）"},
                new String[]{"--builtin", "内置动作，如 PRINT:文本（params 的简写）"},
                new String[]{"--schedule", "调度简写：DAILY 02:30 / FIXED_RATE 30 / CRON 表达式 / ONCE 时间 / DEPENDENT"},
                new String[]{"--schedule-type", "调度类型"},
                new String[]{"--schedule-expr", "调度表达式"},
                new String[]{"--priority", "优先级：HIGH / NORMAL / LOW"},
                new String[]{"--timeout", "超时秒数"},
                new String[]{"--retry", "重试次数"},
                new String[]{"--retry-interval", "重试间隔秒数"},
                new String[]{"--backoff", "是否指数退避（1 / 0）"},
                new String[]{"--alert-after", "连续失败几次告警"},
                new String[]{"--alert-silence", "告警静默期秒数"},
                new String[]{"--tag", "标签，可重复指定"},
                new String[]{"--deps", "前置依赖任务 ID，逗号分隔"})));
        sb.append('\n').append(Ansi.boldCyan("示例")).append('\n')
                .append("  ").append(Ansi.cyan("task add --name 每日备份 --type SHELL --cmd \"echo backup done\""))
                .append(" --schedule \"DAILY 02:30\" --tag backup\n");
        return sb.toString();
    }
}
