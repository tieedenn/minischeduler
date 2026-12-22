package com.minischeduler.schedule;

import com.minischeduler.exception.BizException;
import com.minischeduler.model.Task;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 调度工厂：根据任务的 scheduleType 与 scheduleExpr 创建对应的 Schedule 策略。
 *
 * <p>只负责解析与格式校验；表达式非法统一抛 {@link BizException}(422)。
 * 业务含义校验（如 ONCE 必须晚于当前时间、CRON 必须能在 5 年内命中）由 TaskService 完成。
 */
public final class ScheduleFactory {

    private static final DateTimeFormatter ONCE_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    private static final Pattern DAILY_PATTERN = Pattern.compile("^(\\d{1,2}):(\\d{2})(?::(\\d{2}))?$");

    private ScheduleFactory() {
    }

    /**
     * 按任务的调度类型和表达式创建调度策略。
     *
     * @param task 任务（SCHEDULE 类型，需已设置 scheduleType 与 scheduleExpr）
     * @return 对应的 Schedule 实现
     * @throws BizException 缺少调度类型/表达式或格式非法时抛 422
     */
    public static Schedule from(Task task) {
        if (task == null || task.getScheduleType() == null) {
            throw new BizException(422, "任务缺少调度方式");
        }
        String expr = task.getScheduleExpr();
        if (expr == null || expr.isBlank()) {
            throw new BizException(422, "任务缺少调度表达式");
        }
        String trimmed = expr.trim();

        return switch (task.getScheduleType()) {
            case ONCE -> new OnceSchedule(parseOnce(trimmed));
            case FIXED_RATE -> new FixedRateSchedule(parseInterval(trimmed));
            case DAILY -> parseDaily(trimmed);
            case CRON -> new CronSchedule(CronExpression.parse(trimmed));
        };
    }

    private static LocalDateTime parseOnce(String expr) {
        try {
            return LocalDateTime.parse(expr, ONCE_FORMAT);
        } catch (DateTimeParseException e) {
            throw new BizException(422, "ONCE 时间格式应为 yyyy-MM-dd HH:mm:ss: " + expr);
        }
    }

    private static int parseInterval(String expr) {
        int seconds;
        try {
            seconds = Integer.parseInt(expr);
        } catch (NumberFormatException e) {
            throw new BizException(422, "FIXED_RATE 间隔应为 1~86400 的秒数: " + expr);
        }
        if (seconds < 1 || seconds > 86400) {
            throw new BizException(422, "FIXED_RATE 间隔应为 1~86400 的秒数: " + expr);
        }
        return seconds;
    }

    private static DailySchedule parseDaily(String expr) {
        Matcher matcher = DAILY_PATTERN.matcher(expr);
        if (!matcher.matches()) {
            throw new BizException(422, "DAILY 时间格式应为 HH:mm 或 HH:mm:ss: " + expr);
        }
        int hour = Integer.parseInt(matcher.group(1));
        int minute = Integer.parseInt(matcher.group(2));
        int second = matcher.group(3) == null ? 0 : Integer.parseInt(matcher.group(3));
        if (hour > 23 || minute > 59 || second > 59) {
            throw new BizException(422, "DAILY 时间超出范围: " + expr);
        }
        return new DailySchedule(hour, minute, second);
    }
}
