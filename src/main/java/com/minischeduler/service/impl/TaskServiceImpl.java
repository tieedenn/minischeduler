package com.minischeduler.service.impl;

import com.minischeduler.service.DependencyChecker;
import com.minischeduler.service.TaskForm;
import com.minischeduler.service.TaskService;
import com.minischeduler.dao.DependencyDao;
import com.minischeduler.dao.TagDao;
import com.minischeduler.dao.TaskDao;
import com.minischeduler.dao.TaskRunDao;
import com.minischeduler.dao.jdbc.JdbcDependencyDao;
import com.minischeduler.dao.jdbc.JdbcTagDao;
import com.minischeduler.dao.jdbc.JdbcTaskDao;
import com.minischeduler.dao.jdbc.JdbcTaskRunDao;
import com.minischeduler.exception.BizException;
import com.minischeduler.exception.DaoException;
import com.minischeduler.model.AdminUser;
import com.minischeduler.model.Priority;
import com.minischeduler.model.ScheduleType;
import com.minischeduler.model.Tag;
import com.minischeduler.model.Task;
import com.minischeduler.model.TaskType;
import com.minischeduler.model.TriggerMode;
import com.minischeduler.model.User;
import com.minischeduler.schedule.Schedule;
import com.minischeduler.schedule.ScheduleFactory;
import com.minischeduler.util.DbUtil;
import com.minischeduler.util.RunningTaskRegistry;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 任务管理服务实现（F02 / F07）：任务 CRUD、启停、查询、标签与依赖边维护。
 *
 * <p>所有方法先做权限校验（{@link User#canManageTask(Task)}），再做参数/业务规则校验，
 * 最后把需要原子完成的写操作放进 {@link DbUtil#inTransaction(java.util.function.Supplier)}。
 */
public class TaskServiceImpl implements TaskService {

    private static final int MAX_NAME_LENGTH = 64;
    private static final int MAX_PARAMS_LENGTH = 1024;
    private static final int MAX_TAGS = 5;
    private static final int MAX_TAG_LENGTH = 32;
    private static final int MAX_DEPS = 10;

    private final TaskDao taskDao;
    private final TagDao tagDao;
    private final DependencyDao dependencyDao;
    private final DependencyChecker dependencyChecker;
    private final RunningTaskRegistry runningTasks;

    public TaskServiceImpl() {
        this(new JdbcTaskDao(), new JdbcTagDao(), new JdbcDependencyDao(),
                new JdbcTaskRunDao(), new RunningTaskRegistry());
    }

    public TaskServiceImpl(TaskDao taskDao, TagDao tagDao, DependencyDao dependencyDao,
                           TaskRunDao taskRunDao, RunningTaskRegistry runningTasks) {
        this.taskDao = Objects.requireNonNull(taskDao, "taskDao");
        this.tagDao = Objects.requireNonNull(tagDao, "tagDao");
        this.dependencyDao = Objects.requireNonNull(dependencyDao, "dependencyDao");
        Objects.requireNonNull(taskRunDao, "taskRunDao");
        this.runningTasks = Objects.requireNonNull(runningTasks, "runningTasks");
        this.dependencyChecker = new DependencyChecker(dependencyDao);
    }

    @Override
    public Task create(User operator, TaskForm form) {
        requireOperator(operator);
        if (form == null) {
            throw new BizException(400, "任务参数不能为空");
        }
        LocalDateTime now = now();

        Task task = new Task();
        task.setUserId(operator.getId());

        // ---- 必填字段 ----
        task.setName(requireName(form.getName()));
        if (form.getType() == null) {
            throw new BizException(400, "任务类型 type 不能为空");
        }
        task.setTaskType(form.getType());
        task.setParams(requireParams(form.getParams()));

        // ---- 可选字段（未传取默认值） ----
        TriggerMode triggerMode = form.getTriggerMode() == null ? TriggerMode.SCHEDULE : form.getTriggerMode();
        task.setTriggerMode(triggerMode);
        task.setPriority(form.getPriority() == null ? Priority.NORMAL : form.getPriority());
        task.setTimeoutSec(checkRange("timeout", form.getTimeout() == null ? 30 : form.getTimeout(), 1, 3600));
        task.setRetryLimit(checkRange("retry", form.getRetry() == null ? 0 : form.getRetry(), 0, 5));
        task.setRetryIntervalSec(checkRange("retryInterval",
                form.getRetryInterval() == null ? 5 : form.getRetryInterval(), 1, 3600));
        task.setRetryBackoff(form.getBackoff() == null || form.getBackoff());
        task.setAlertAfterFails(checkRange("alertAfter",
                form.getAlertAfter() == null ? 1 : form.getAlertAfter(), 1, 10));
        task.setAlertSilenceSec(checkRange("alertSilence",
                form.getAlertSilence() == null ? 300 : form.getAlertSilence(), 0, 86400));

        List<String> tags = normalizeTags(form.getTags());
        List<Long> depIds = normalizeDepIds(form.getDepIds());

        if (triggerMode == TriggerMode.SCHEDULE) {
            if (!depIds.isEmpty()) {
                throw new BizException(422, "仅 DEPENDENT 任务可以设置前置依赖");
            }
            if (form.getScheduleType() == null) {
                throw new BizException(400, "SCHEDULE 任务必须指定调度方式 scheduleType");
            }
            if (form.getScheduleExpr() == null || form.getScheduleExpr().isBlank()) {
                throw new BizException(400, "SCHEDULE 任务必须指定调度表达式 scheduleExpr");
            }
            task.setScheduleType(form.getScheduleType());
            task.setScheduleExpr(form.getScheduleExpr().trim());
            task.setNextRunTime(computeNextRunTime(task, now));
        } else {
            if (form.getScheduleType() != null
                    || (form.getScheduleExpr() != null && !form.getScheduleExpr().isBlank())) {
                throw new BizException(422, "DEPENDENT 任务不能设置调度方式或调度表达式");
            }
            if (depIds.isEmpty()) {
                throw new BizException(422, "DEPENDENT 任务必须指定 1~10 个前置任务");
            }
            if (depIds.size() > MAX_DEPS) {
                throw new BizException(422, "前置任务最多 " + MAX_DEPS + " 个");
            }
            validateDependencies(operator, 0L, depIds);
            task.setScheduleType(null);
            task.setScheduleExpr(null);
            task.setNextRunTime(null);
        }

        task.setEnabled(true);
        task.setConsecutiveFails(0);
        task.setLastAlertTime(null);
        checkNameUnique(operator.getId(), task.getName(), 0L);

        long taskId;
        try {
            taskId = DbUtil.inTransaction(() -> {
                try {
                    taskDao.insert(task);
                } catch (DaoException e) {
                    if (isDuplicateKey(e)) {
                        throw new BizException(409, "任务名已存在: " + task.getName());
                    }
                    throw e;
                }
                bindTags(task.getId(), tags);
                for (Long depId : depIds) {
                    dependencyDao.insert(task.getId(), depId);
                }
                return task.getId();
            });
        } catch (BizException e) {
            throw e;
        }
        return loadWithDetails(taskId);
    }

    @Override
    public Task update(User operator, long taskId, TaskForm form) {
        requireOperator(operator);
        if (form == null) {
            throw new BizException(400, "任务参数不能为空");
        }
        Task task = loadOwned(operator, taskId);
        boolean running = runningTasks.contains(taskId);

        boolean scheduleFieldProvided = form.getTriggerMode() != null
                || form.getScheduleType() != null
                || form.getScheduleExpr() != null
                || form.getDepIds() != null;
        if (running && scheduleFieldProvided) {
            throw new BizException(409, "任务正在执行中，不能修改调度配置");
        }

        LocalDateTime now = now();
        TriggerMode oldMode = task.getTriggerMode();
        TriggerMode newMode = form.getTriggerMode() == null ? oldMode : form.getTriggerMode();

        // ---- 基础字段：非 null 才更新 ----
        if (form.getName() != null) {
            String name = requireName(form.getName());
            checkNameUnique(task.getUserId(), name, taskId);
            task.setName(name);
        }
        if (form.getType() != null) {
            task.setTaskType(form.getType());
        }
        if (form.getParams() != null) {
            task.setParams(requireParams(form.getParams()));
        }
        if (form.getPriority() != null) {
            task.setPriority(form.getPriority());
        }
        if (form.getTimeout() != null) {
            task.setTimeoutSec(checkRange("timeout", form.getTimeout(), 1, 3600));
        }
        if (form.getRetry() != null) {
            task.setRetryLimit(checkRange("retry", form.getRetry(), 0, 5));
        }
        if (form.getRetryInterval() != null) {
            task.setRetryIntervalSec(checkRange("retryInterval", form.getRetryInterval(), 1, 3600));
        }
        if (form.getBackoff() != null) {
            task.setRetryBackoff(form.getBackoff());
        }
        if (form.getAlertAfter() != null) {
            task.setAlertAfterFails(checkRange("alertAfter", form.getAlertAfter(), 1, 10));
        }
        if (form.getAlertSilence() != null) {
            task.setAlertSilenceSec(checkRange("alertSilence", form.getAlertSilence(), 0, 86400));
        }

        // ---- 触发方式与调度字段 ----
        task.setTriggerMode(newMode);
        boolean scheduleChanged = false;
        List<Long> depsToApply = null;   // null 表示不改依赖边

        if (newMode == TriggerMode.SCHEDULE) {
            if (form.getDepIds() != null && !normalizeDepIds(form.getDepIds()).isEmpty()) {
                throw new BizException(422, "仅 DEPENDENT 任务可以设置前置依赖");
            }
            if (form.getScheduleType() != null) {
                task.setScheduleType(form.getScheduleType());
                scheduleChanged = true;
            }
            if (form.getScheduleExpr() != null) {
                if (form.getScheduleExpr().isBlank()) {
                    throw new BizException(400, "调度表达式不能为空");
                }
                task.setScheduleExpr(form.getScheduleExpr().trim());
                scheduleChanged = true;
            }
            if (oldMode == TriggerMode.DEPENDENT) {
                // 从依赖任务改为定时任务：清空原有依赖边，并要求补齐调度方式与表达式
                scheduleChanged = true;
                depsToApply = List.of();
            } else if (form.getDepIds() != null) {
                depsToApply = List.of();     // 传入空列表表示清空（SCHEDULE 正常没有依赖）
            }
            if (task.getScheduleType() == null) {
                throw new BizException(400, "SCHEDULE 任务必须指定调度方式 scheduleType");
            }
            if (task.getScheduleExpr() == null || task.getScheduleExpr().isBlank()) {
                throw new BizException(400, "SCHEDULE 任务必须指定调度表达式 scheduleExpr");
            }
            if (scheduleChanged) {
                task.setNextRunTime(computeNextRunTime(task, now));
            }
        } else {
            // DEPENDENT
            if (form.getScheduleType() != null
                    || (form.getScheduleExpr() != null && !form.getScheduleExpr().isBlank())) {
                throw new BizException(422, "DEPENDENT 任务不能设置调度方式或调度表达式");
            }
            task.setScheduleType(null);
            task.setScheduleExpr(null);
            task.setNextRunTime(null);

            if (form.getDepIds() != null) {
                depsToApply = normalizeDepIds(form.getDepIds());
            } else if (oldMode == TriggerMode.SCHEDULE) {
                depsToApply = dependencyDao.findPrereqIds(taskId);
            }
            if (depsToApply != null) {
                if (depsToApply.isEmpty()) {
                    throw new BizException(422, "DEPENDENT 任务必须指定 1~10 个前置任务");
                }
                if (depsToApply.size() > MAX_DEPS) {
                    throw new BizException(422, "前置任务最多 " + MAX_DEPS + " 个");
                }
                validateDependencies(operator, taskId, depsToApply);
            }
        }

        // ---- 标签：null 不改，空列表清空 ----
        List<String> tagsToApply = form.getTags() == null ? null : normalizeTags(form.getTags());
        final List<Long> finalDeps = depsToApply;

        try {
            DbUtil.inTransaction(() -> {
                try {
                    taskDao.update(task);
                } catch (DaoException e) {
                    if (isDuplicateKey(e)) {
                        throw new BizException(409, "任务名已存在: " + task.getName());
                    }
                    throw e;
                }
                if (tagsToApply != null) {
                    tagDao.unbindAll(taskId);
                    bindTags(taskId, tagsToApply);
                }
                if (finalDeps != null) {
                    List<Long> oldDeps = dependencyDao.findPrereqIds(taskId);
                    for (Long old : oldDeps) {
                        if (!finalDeps.contains(old)) {
                            dependencyDao.delete(taskId, old);
                        }
                    }
                    for (Long dep : finalDeps) {
                        if (!oldDeps.contains(dep)) {
                            dependencyDao.insert(taskId, dep);
                        }
                    }
                }
                return null;
            });
        } catch (BizException e) {
            throw e;
        }
        return loadWithDetails(taskId);
    }

    @Override
    public void enable(User operator, long taskId) {
        requireOperator(operator);
        Task task = loadOwned(operator, taskId);
        if (task.isEnabled()) {
            throw new BizException(409, "任务已是启用状态: " + taskId);
        }
        if (task.getTriggerMode() == TriggerMode.SCHEDULE) {
            task.setNextRunTime(computeNextRunTime(task, now()));
        } else {
            task.setNextRunTime(null);
        }
        task.setEnabled(true);
        taskDao.update(task);
    }

    @Override
    public void disable(User operator, long taskId) {
        requireOperator(operator);
        Task task = loadOwned(operator, taskId);
        task.setEnabled(false);
        task.setNextRunTime(null);
        taskDao.update(task);
    }

    @Override
    public void delete(User operator, long taskId) {
        requireOperator(operator);
        Task task = loadOwned(operator, taskId);
        if (runningTasks.contains(taskId)) {
            throw new BizException(409, "任务正在执行中，不能删除: " + taskId);
        }
        DbUtil.inTransaction(() -> {
            taskDao.deleteById(taskId);
            return null;
        });
    }

    @Override
    public Task get(User operator, long taskId) {
        requireOperator(operator);
        Task task = loadOwned(operator, taskId);
        fillDetails(task);
        return task;
    }

    @Override
    public List<Task> list(User operator, String tag, Boolean enabled, boolean all) {
        requireOperator(operator);
        if (all && !(operator instanceof AdminUser)) {
            throw new BizException(403, "只有管理员可以查看全部用户的任务");
        }
        List<Task> tasks = all ? taskDao.findAll() : taskDao.findByUserId(operator.getId());
        List<Task> result = new ArrayList<>();
        String tagName = (tag == null || tag.isBlank()) ? null : tag.trim();
        for (Task task : tasks) {
            if (enabled != null && task.isEnabled() != enabled) {
                continue;
            }
            if (tagName != null && !hasTag(task.getId(), tagName)) {
                continue;
            }
            result.add(task);
        }
        result.sort(Comparator.comparingLong(Task::getId));
        return result;
    }

    @Override
    public void addDependency(User operator, long taskId, long prereqId) {
        requireOperator(operator);
        loadOwned(operator, taskId);
        if (taskId == prereqId) {
            throw new BizException(422, "任务不能依赖自己: " + taskId);
        }
        Task prereq = taskDao.findById(prereqId);
        if (prereq == null) {
            throw new BizException(404, "前置任务不存在: " + prereqId);
        }
        if (!operator.canManageTask(prereq)) {
            throw new BizException(403, "无权访问前置任务: " + prereqId);
        }
        if (dependencyDao.exists(taskId, prereqId)) {
            return;     // 重复添加视为成功（幂等）
        }
        if (dependencyDao.findPrereqIds(taskId).size() >= MAX_DEPS) {
            throw new BizException(422, "前置任务最多 " + MAX_DEPS + " 个");
        }
        dependencyChecker.assertNoCycle(taskId, prereqId);
        DbUtil.inTransaction(() -> {
            dependencyDao.insert(taskId, prereqId);
            return null;
        });
    }

    @Override
    public void removeDependency(User operator, long taskId, long prereqId) {
        requireOperator(operator);
        loadOwned(operator, taskId);
        if (!dependencyDao.exists(taskId, prereqId)) {
            throw new BizException(404, "依赖边不存在: " + taskId + " -> " + prereqId);
        }
        DbUtil.inTransaction(() -> {
            dependencyDao.delete(taskId, prereqId);
            return null;
        });
    }

    @Override
    public List<Tag> listTags(User operator) {
        requireOperator(operator);
        return tagDao.findAll();
    }

    /* ===================== 私有辅助方法 ===================== */

    private static void requireOperator(User operator) {
        if (operator == null) {
            throw new BizException(401, "未登录");
        }
    }

    /** 加载任务并校验存在与操作权限。 */
    private Task loadOwned(User operator, long taskId) {
        Task task = taskDao.findById(taskId);
        if (task == null) {
            throw new BizException(404, "任务不存在: " + taskId);
        }
        if (!operator.canManageTask(task)) {
            throw new BizException(403, "无权操作该任务: " + taskId);
        }
        return task;
    }

    private Task loadWithDetails(long taskId) {
        Task task = taskDao.findById(taskId);
        if (task != null) {
            fillDetails(task);
        }
        return task;
    }

    /** 填充非数据库字段：标签名列表与前置任务 id 列表（TASK_GET 使用）。 */
    private void fillDetails(Task task) {
        List<String> tagNames = new ArrayList<>();
        for (Tag tag : tagDao.findByTaskId(task.getId())) {
            tagNames.add(tag.getName());
        }
        task.setTags(tagNames);
        task.setDepIds(dependencyDao.findPrereqIds(task.getId()));
    }

    private boolean hasTag(long taskId, String tagName) {
        for (Tag tag : tagDao.findByTaskId(taskId)) {
            if (tag.getName().equalsIgnoreCase(tagName)) {
                return true;
            }
        }
        return false;
    }

    private static String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new BizException(400, "任务名 name 不能为空");
        }
        String trimmed = name.trim();
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new BizException(422, "任务名长度不能超过 " + MAX_NAME_LENGTH + " 个字符");
        }
        return trimmed;
    }

    private static String requireParams(String params) {
        if (params == null || params.isBlank()) {
            throw new BizException(400, "任务参数 params 不能为空");
        }
        if (params.length() > MAX_PARAMS_LENGTH) {
            throw new BizException(422, "任务参数长度不能超过 " + MAX_PARAMS_LENGTH + " 个字符");
        }
        return params;
    }

    private static int checkRange(String field, int value, int min, int max) {
        if (value < min || value > max) {
            throw new BizException(422, field + " 必须在 " + min + "~" + max + " 之间，当前值: " + value);
        }
        return value;
    }

    /** 校验并整理标签：去空白、去重，最多 5 个，每个 1~32 字符。 */
    private static List<String> normalizeTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return List.of();
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String tag : tags) {
            if (tag == null) {
                throw new BizException(400, "标签名不能为 null");
            }
            String trimmed = tag.trim();
            if (trimmed.isEmpty() || trimmed.length() > MAX_TAG_LENGTH) {
                throw new BizException(422, "标签长度须为 1~" + MAX_TAG_LENGTH + " 个字符: " + tag);
            }
            unique.add(trimmed);
        }
        if (unique.size() > MAX_TAGS) {
            throw new BizException(422, "标签最多 " + MAX_TAGS + " 个");
        }
        return new ArrayList<>(unique);
    }

    /** 校验并整理前置任务 id：去重，保持顺序。 */
    private static List<Long> normalizeDepIds(List<Long> depIds) {
        if (depIds == null || depIds.isEmpty()) {
            return List.of();
        }
        Set<Long> unique = new LinkedHashSet<>();
        for (Long id : depIds) {
            if (id == null) {
                throw new BizException(400, "前置任务 id 不能为 null");
            }
            unique.add(id);
        }
        if (unique.size() > MAX_DEPS) {
            throw new BizException(422, "前置任务最多 " + MAX_DEPS + " 个");
        }
        return new ArrayList<>(unique);
    }

    /**
     * 校验前置任务存在、当前操作者有权访问，并检查依赖图无环。
     *
     * @param taskId 下游任务 id；创建新任务时传 0（新任务尚未入图，不会成环）
     */
    private void validateDependencies(User operator, long taskId, List<Long> depIds) {
        for (Long depId : depIds) {
            if (taskId != 0L && depId == taskId) {
                throw new BizException(422, "任务不能依赖自己: " + taskId);
            }
            Task prereq = taskDao.findById(depId);
            if (prereq == null) {
                throw new BizException(404, "前置任务不存在: " + depId);
            }
            if (!operator.canManageTask(prereq)) {
                throw new BizException(403, "无权访问前置任务: " + depId);
            }
            if (taskId != 0L) {
                dependencyChecker.assertNoCycle(taskId, depId);
            }
        }
    }

    /**
     * 按任务的调度配置计算下次执行时间；表达式非法、ONCE 已过期或 cron 永不命中抛 422。
     */
    private static LocalDateTime computeNextRunTime(Task task, LocalDateTime base) {
        Schedule schedule = ScheduleFactory.from(task);
        LocalDateTime next = schedule.nextAfter(base);
        if (task.getScheduleType() == ScheduleType.ONCE) {
            if (next == null) {
                throw new BizException(422, "一次性任务执行时间必须晚于当前时间");
            }
            return next;
        }
        if (next == null) {
            throw new BizException(422, "cron 表达式永不命中");
        }
        return next;
    }

    private void checkNameUnique(long userId, String name, long excludeTaskId) {
        for (Task existing : taskDao.findByUserId(userId)) {
            if (existing.getId() != excludeTaskId && existing.getName().equalsIgnoreCase(name)) {
                throw new BizException(409, "任务名已存在: " + name);
            }
        }
    }

    private void bindTags(long taskId, List<String> tags) {
        for (String name : tags) {
            long tagId = tagDao.findOrCreate(name);
            tagDao.bind(taskId, tagId);
        }
    }

    private static LocalDateTime now() {
        return LocalDateTime.now().withNano(0);
    }

    /** 判断 DaoException 是否由 MySQL 唯一索引冲突（1062）引起。 */
    private static boolean isDuplicateKey(DaoException e) {
        Throwable cause = e.getCause();
        if (cause instanceof SQLException sql) {
            return sql.getErrorCode() == 1062 || "23000".equals(sql.getSQLState());
        }
        return false;
    }
}
