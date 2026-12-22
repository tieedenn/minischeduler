package com.minischeduler.server;

import com.minischeduler.exception.BizException;
import com.minischeduler.model.Notification;
import com.minischeduler.model.Priority;
import com.minischeduler.model.ScheduleType;
import com.minischeduler.model.Tag;
import com.minischeduler.model.Task;
import com.minischeduler.model.TaskRun;
import com.minischeduler.model.TaskType;
import com.minischeduler.model.TriggerMode;
import com.minischeduler.model.User;
import com.minischeduler.service.AuthService;
import com.minischeduler.service.ExecutionService;
import com.minischeduler.service.TaskForm;
import com.minischeduler.service.TaskService;
import com.minischeduler.util.ProtocolCodec;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 命令分发器：把解析后的协议请求路由到对应的 Service 方法，并把结果转换成响应行。
 *
 * <p>控制层只做三件事：参数解析（缺参/格式错误转 400）、登录校验、调用 Service；
 * 业务校验全部在 Service 内完成，控制层不直接访问 DAO。
 */
public class CommandDispatcher {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AuthService authService;
    private final TaskService taskService;
    private final ExecutionService executionService;

    public CommandDispatcher(AuthService authService, TaskService taskService,
                             ExecutionService executionService) {
        this.authService = authService;
        this.taskService = taskService;
        this.executionService = executionService;
    }

    /**
     * 处理一条请求并返回响应。QUIT 由 ClientHandler 在调用本方法前拦截。
     *
     * @throws BizException 参数或业务规则错误（由上层统一转成 ERR 响应）
     */
    public ProtocolCodec.Response dispatch(Session session, ProtocolCodec.Request request) {
        String command = request.getCommand();
        switch (command) {
            case "PING":
                return ProtocolCodec.Response.ok(row("status", "PONG"));
            case "REGISTER":
                return register(session, request);
            case "LOGIN":
                return login(session, request);
            case "LOGOUT":
                session.requireLogin();
                session.clear();
                return ProtocolCodec.Response.ok();
            case "WHOAMI": {
                User user = session.requireLogin();
                return ProtocolCodec.Response.ok(row("username", user.getUsername(), "role", user.roleName()));
            }
            case "TASK_ADD":
                return taskAdd(session, request);
            case "TASK_UPDATE":
                return taskUpdate(session, request);
            case "TASK_ENABLE":
                return taskEnable(session, request);
            case "TASK_DISABLE":
                return taskDisable(session, request);
            case "TASK_DELETE":
                return taskDelete(session, request);
            case "TASK_LIST":
                return taskList(session, request);
            case "TASK_GET":
                return taskGet(session, request);
            case "TASK_RUN":
                return taskRun(session, request);
            case "RUN_LIST":
                return runList(session, request);
            case "RUN_GET":
                return runGet(session, request);
            case "DEP_ADD":
                return depAdd(session, request);
            case "DEP_REMOVE":
                return depRemove(session, request);
            case "TAG_LIST":
                return tagList(session);
            default:
                throw new BizException(400, "未知命令: " + command);
        }
    }

    /* ===================== 账号 ===================== */

    private ProtocolCodec.Response register(Session session, ProtocolCodec.Request req) {
        if (session.isLoggedIn()) {
            throw new BizException(400, "当前连接已登录，不能重复注册");
        }
        String username = required(req, "username");
        String password = requiredRaw(req, "password");
        User user = authService.register(username, password);
        return ProtocolCodec.Response.ok(row(
                "userId", String.valueOf(user.getId()),
                "username", user.getUsername()));
    }

    private ProtocolCodec.Response login(Session session, ProtocolCodec.Request req) {
        if (session.isLoggedIn()) {
            throw new BizException(400, "当前连接已登录，不能重复登录");
        }
        String username = required(req, "username");
        String password = requiredRaw(req, "password");
        User user = authService.login(username, password);
        session.setUser(user);
        return ProtocolCodec.Response.ok(row(
                "username", user.getUsername(),
                "role", user.roleName()));
    }

    /* ===================== 任务管理 ===================== */

    private ProtocolCodec.Response taskAdd(Session session, ProtocolCodec.Request req) {
        User operator = session.requireLogin();
        TaskForm form = buildForm(req);
        Task task = taskService.create(operator, form);
        return ProtocolCodec.Response.ok(row(
                "taskId", String.valueOf(task.getId()),
                "nextRunTime", fmt(task.getNextRunTime())));
    }

    private ProtocolCodec.Response taskUpdate(Session session, ProtocolCodec.Request req) {
        User operator = session.requireLogin();
        long id = requiredLong(req, "id");
        Task task = taskService.update(operator, id, buildForm(req));
        return ProtocolCodec.Response.ok(row(
                "taskId", String.valueOf(task.getId()),
                "nextRunTime", fmt(task.getNextRunTime())));
    }

    private ProtocolCodec.Response taskEnable(Session session, ProtocolCodec.Request req) {
        User operator = session.requireLogin();
        long id = requiredLong(req, "id");
        taskService.enable(operator, id);
        Task task = taskService.get(operator, id);
        return ProtocolCodec.Response.ok(row(
                "taskId", String.valueOf(id),
                "nextRunTime", fmt(task.getNextRunTime())));
    }

    private ProtocolCodec.Response taskDisable(Session session, ProtocolCodec.Request req) {
        User operator = session.requireLogin();
        long id = requiredLong(req, "id");
        taskService.disable(operator, id);
        return ProtocolCodec.Response.ok(row("taskId", String.valueOf(id)));
    }

    private ProtocolCodec.Response taskDelete(Session session, ProtocolCodec.Request req) {
        User operator = session.requireLogin();
        long id = requiredLong(req, "id");
        taskService.delete(operator, id);
        return ProtocolCodec.Response.ok(row("taskId", String.valueOf(id)));
    }

    private ProtocolCodec.Response taskList(Session session, ProtocolCodec.Request req) {
        User operator = session.requireLogin();
        String tag = req.has("tag") ? req.get("tag") : null;
        Boolean enabled = optionalBool(req, "enabled");
        Boolean all = optionalBool(req, "all");
        List<Task> tasks = taskService.list(operator, tag, enabled, all != null && all);
        List<Map<String, String>> rows = new ArrayList<>();
        for (Task task : tasks) {
            rows.add(row(
                    "id", String.valueOf(task.getId()),
                    "name", task.getName(),
                    "type", task.getTaskType().name(),
                    "triggerMode", task.getTriggerMode().name(),
                    "schedule", scheduleOf(task),
                    "priority", task.getPriority().name(),
                    "enabled", task.isEnabled() ? "1" : "0",
                    "nextRunTime", fmt(task.getNextRunTime()),
                    "consecutiveFails", String.valueOf(task.getConsecutiveFails())));
        }
        return ProtocolCodec.Response.ok(rows);
    }

    private ProtocolCodec.Response taskGet(Session session, ProtocolCodec.Request req) {
        User operator = session.requireLogin();
        long id = requiredLong(req, "id");
        Task task = taskService.get(operator, id);
        List<String> tagNames = task.getTags() == null ? List.of() : task.getTags();
        List<Long> depIds = task.getDepIds() == null ? List.of() : task.getDepIds();
        return ProtocolCodec.Response.ok(row(
                "id", String.valueOf(task.getId()),
                "userId", String.valueOf(task.getUserId()),
                "name", task.getName(),
                "type", task.getTaskType().name(),
                "params", task.getParams(),
                "triggerMode", task.getTriggerMode().name(),
                "scheduleType", task.getScheduleType() == null ? "" : task.getScheduleType().name(),
                "scheduleExpr", task.getScheduleExpr() == null ? "" : task.getScheduleExpr(),
                "priority", task.getPriority().name(),
                "timeout", String.valueOf(task.getTimeoutSec()),
                "retry", String.valueOf(task.getRetryLimit()),
                "retryInterval", String.valueOf(task.getRetryIntervalSec()),
                "backoff", task.isRetryBackoff() ? "1" : "0",
                "alertAfter", String.valueOf(task.getAlertAfterFails()),
                "alertSilence", String.valueOf(task.getAlertSilenceSec()),
                "enabled", task.isEnabled() ? "1" : "0",
                "nextRunTime", fmt(task.getNextRunTime()),
                "consecutiveFails", String.valueOf(task.getConsecutiveFails()),
                "lastAlertTime", fmt(task.getLastAlertTime()),
                "createdAt", fmt(task.getCreatedAt()),
                "updatedAt", fmt(task.getUpdatedAt()),
                "tags", String.join(",", tagNames),
                "deps", joinIds(depIds)));
    }

    /* ===================== 执行记录 ===================== */

    private ProtocolCodec.Response taskRun(Session session, ProtocolCodec.Request req) {
        User operator = session.requireLogin();
        long id = requiredLong(req, "id");
        TaskRun run = executionService.manualTrigger(operator, id);
        return ProtocolCodec.Response.ok(row("runId", String.valueOf(run.getId())));
    }

    private ProtocolCodec.Response runList(Session session, ProtocolCodec.Request req) {
        User operator = session.requireLogin();
        long taskId = requiredLong(req, "taskId");
        int limit = optionalInt(req, "limit", 10);
        List<TaskRun> runs = executionService.listRuns(operator, taskId, limit);
        List<Map<String, String>> rows = new ArrayList<>();
        for (TaskRun run : runs) {
            rows.add(row(
                    "id", String.valueOf(run.getId()),
                    "status", run.getStatus().name(),
                    "triggerSource", run.getTriggerSource().name(),
                    "attemptNo", String.valueOf(run.getAttemptNo()),
                    "startTime", fmt(run.getStartTime()),
                    "durationMs", run.getDurationMs() == null ? "" : String.valueOf(run.getDurationMs()),
                    "skipReason", run.getSkipReason() == null ? "" : run.getSkipReason().name()));
        }
        return ProtocolCodec.Response.ok(rows);
    }

    private ProtocolCodec.Response runGet(Session session, ProtocolCodec.Request req) {
        User operator = session.requireLogin();
        long runId = requiredLong(req, "runId");
        TaskRun run = executionService.getRun(operator, runId);
        return ProtocolCodec.Response.ok(row(
                "id", String.valueOf(run.getId()),
                "taskId", String.valueOf(run.getTaskId()),
                "triggerSource", run.getTriggerSource().name(),
                "status", run.getStatus().name(),
                "attemptNo", String.valueOf(run.getAttemptNo()),
                "skipReason", run.getSkipReason() == null ? "" : run.getSkipReason().name(),
                "startTime", fmt(run.getStartTime()),
                "endTime", fmt(run.getEndTime()),
                "durationMs", run.getDurationMs() == null ? "" : String.valueOf(run.getDurationMs()),
                "exitCode", run.getExitCode() == null ? "" : String.valueOf(run.getExitCode()),
                "output", run.getOutput() == null ? "" : run.getOutput(),
                "errorMsg", run.getErrorMsg() == null ? "" : run.getErrorMsg(),
                "createdAt", fmt(run.getCreatedAt())));
    }

    /* ===================== 依赖与标签 ===================== */

    private ProtocolCodec.Response depAdd(Session session, ProtocolCodec.Request req) {
        User operator = session.requireLogin();
        long taskId = requiredLong(req, "taskId");
        long prereqId = requiredLong(req, "prereqId");
        taskService.addDependency(operator, taskId, prereqId);
        return ProtocolCodec.Response.ok(row(
                "taskId", String.valueOf(taskId),
                "prereqId", String.valueOf(prereqId)));
    }

    private ProtocolCodec.Response depRemove(Session session, ProtocolCodec.Request req) {
        User operator = session.requireLogin();
        long taskId = requiredLong(req, "taskId");
        long prereqId = requiredLong(req, "prereqId");
        taskService.removeDependency(operator, taskId, prereqId);
        return ProtocolCodec.Response.ok(row(
                "taskId", String.valueOf(taskId),
                "prereqId", String.valueOf(prereqId)));
    }

    private ProtocolCodec.Response tagList(Session session) {
        session.requireLogin();
        List<Tag> tags = taskService.listTags(session.getUser());
        List<Map<String, String>> rows = new ArrayList<>();
        for (Tag tag : tags) {
            rows.add(row("id", String.valueOf(tag.getId()), "name", tag.getName()));
        }
        return ProtocolCodec.Response.ok(rows);
    }

    /* ===================== 参数解析与格式化 ===================== */

    /** 把 TASK_ADD / TASK_UPDATE 的协议参数映射成 TaskForm；未出现的键保持 null。 */
    private TaskForm buildForm(ProtocolCodec.Request req) {
        TaskForm form = new TaskForm();
        if (req.has("name")) {
            form.setName(req.get("name"));
        }
        if (req.has("type")) {
            form.setType(parseEnum(TaskType.class, req.get("type"), "type"));
        }
        if (req.has("params")) {
            form.setParams(req.get("params"));
        }
        if (req.has("triggerMode")) {
            form.setTriggerMode(parseEnum(TriggerMode.class, req.get("triggerMode"), "triggerMode"));
        }
        if (req.has("scheduleType")) {
            form.setScheduleType(parseEnum(ScheduleType.class, req.get("scheduleType"), "scheduleType"));
        }
        if (req.has("scheduleExpr")) {
            form.setScheduleExpr(req.get("scheduleExpr"));
        }
        if (req.has("priority")) {
            form.setPriority(parseEnum(Priority.class, req.get("priority"), "priority"));
        }
        if (req.has("timeout")) {
            form.setTimeout(parseIntValue(req.get("timeout"), "timeout"));
        }
        if (req.has("retry")) {
            form.setRetry(parseIntValue(req.get("retry"), "retry"));
        }
        if (req.has("retryInterval")) {
            form.setRetryInterval(parseIntValue(req.get("retryInterval"), "retryInterval"));
        }
        if (req.has("backoff")) {
            form.setBackoff(parseBoolValue(req.get("backoff"), "backoff"));
        }
        if (req.has("alertAfter")) {
            form.setAlertAfter(parseIntValue(req.get("alertAfter"), "alertAfter"));
        }
        if (req.has("alertSilence")) {
            form.setAlertSilence(parseIntValue(req.get("alertSilence"), "alertSilence"));
        }
        if (req.has("tags")) {
            form.setTags(parseTags(req.get("tags")));
        }
        if (req.has("deps")) {
            form.setDepIds(parseIds(req.get("deps"), "deps"));
        }
        return form;
    }

    private static String required(ProtocolCodec.Request req, String key) {
        String value = req.get(key);
        if (value == null || value.isBlank()) {
            throw new BizException(400, "缺少必填参数: " + key);
        }
        return value.trim();
    }

    /** 密码等原样取值，不 trim，只判空。 */
    private static String requiredRaw(ProtocolCodec.Request req, String key) {
        String value = req.get(key);
        if (value == null || value.isEmpty()) {
            throw new BizException(400, "缺少必填参数: " + key);
        }
        return value;
    }

    private static long requiredLong(ProtocolCodec.Request req, String key) {
        String value = required(req, key);
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new BizException(400, "参数 " + key + " 不是合法整数: " + value);
        }
    }

    private static Integer optionalInt(ProtocolCodec.Request req, String key, int defaultValue) {
        if (!req.has(key) || req.get(key).isBlank()) {
            return defaultValue;
        }
        return parseIntValue(req.get(key), key);
    }

    private static int parseIntValue(String raw, String key) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new BizException(400, "参数 " + key + " 不是合法整数: " + raw);
        }
    }

    private static Boolean optionalBool(ProtocolCodec.Request req, String key) {
        if (!req.has(key) || req.get(key).isBlank()) {
            return null;
        }
        return parseBoolValue(req.get(key), key);
    }

    private static boolean parseBoolValue(String raw, String key) {
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if ("1".equals(value) || "true".equals(value)) {
            return true;
        }
        if ("0".equals(value) || "false".equals(value)) {
            return false;
        }
        throw new BizException(400, "参数 " + key + " 只能为 1/0: " + raw);
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String raw, String key) {
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BizException(400, "参数 " + key + " 取值非法: " + raw);
        }
    }

    /** 逗号分隔的标签；空串表示空列表。 */
    private static List<String> parseTags(String raw) {
        if (raw == null || raw.isBlank()) {
            return new ArrayList<>();
        }
        return new ArrayList<>(Arrays.asList(raw.split(",", -1)));
    }

    /** 逗号分隔的任务 id 列表；空串表示空列表。 */
    private static List<Long> parseIds(String raw, String key) {
        List<Long> ids = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return ids;
        }
        for (String part : raw.split(",", -1)) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                throw new BizException(400, "参数 " + key + " 含空的 id");
            }
            try {
                ids.add(Long.parseLong(trimmed));
            } catch (NumberFormatException e) {
                throw new BizException(400, "参数 " + key + " 不是合法 id 列表: " + raw);
            }
        }
        return ids;
    }

    /** 按参数顺序构造一行响应字段。 */
    private static Map<String, String> row(String... keyValues) {
        Map<String, String> row = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            row.put(keyValues[i], keyValues[i + 1] == null ? "" : keyValues[i + 1]);
        }
        return row;
    }

    private static String scheduleOf(Task task) {
        if (task.getTriggerMode() == TriggerMode.DEPENDENT) {
            return "DEPENDENT";
        }
        return task.getScheduleType().name() + " " + task.getScheduleExpr();
    }

    private static String joinIds(List<Long> ids) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(ids.get(i));
        }
        return sb.toString();
    }

    private static String fmt(LocalDateTime time) {
        return time == null ? "" : time.format(TIME_FORMAT);
    }
}
