package com.minischeduler.schedule;

import com.minischeduler.exception.BizException;

import java.time.LocalDateTime;

/**
 * 5 段 Cron 表达式（分 时 日 月 周），秒固定为 0。
 *
 * <p>每段支持：{@code *}、单值、列表 {@code a,b}、范围 {@code a-b}、
 * 步长 {@code *}{@code /k} 与 {@code a-b/k}。周字段 0 与 7 都表示周日。
 * 不支持英文月份/星期缩写、?、L、W、#。日与周同时受限时按标准 cron 语义取“或”。
 *
 * <p>解析失败抛出 {@link BizException}(422)；{@link #next(LocalDateTime)} 从 base 的
 * 下一分钟开始向后搜索，最多 5 年，找不到返回 null。
 */
public class CronExpression {

    /** 最多向后搜索的年数。 */
    private static final int MAX_SEARCH_YEARS = 5;

    private final boolean[] minutes = new boolean[60];   // 0~59
    private final boolean[] hours = new boolean[24];     // 0~23
    private final boolean[] days = new boolean[32];      // 1~31
    private final boolean[] months = new boolean[13];    // 1~12
    private final boolean[] weekdays = new boolean[8];   // 0~7，0 与 7 均为周日

    private boolean domWildcard;
    private boolean dowWildcard;

    private CronExpression() {
    }

    /**
     * 解析 5 段 Cron 表达式。
     *
     * @param expr 形如 "分 时 日 月 周"
     * @return 解析后的表达式对象
     * @throws BizException 表达式为空、段数不对或任意字段非法时抛 422
     */
    public static CronExpression parse(String expr) {
        if (expr == null || expr.isBlank()) {
            throw new BizException(422, "Cron 表达式不能为空");
        }
        String trimmed = expr.trim();
        String[] parts = trimmed.split("\\s+");
        if (parts.length != 5) {
            throw new BizException(422, "Cron 表达式必须为 5 段（分 时 日 月 周）: " + expr);
        }
        CronExpression cron = new CronExpression();
        parseField(parts[0], 0, 59, cron.minutes, "分", expr);
        parseField(parts[1], 0, 23, cron.hours, "时", expr);
        parseField(parts[2], 1, 31, cron.days, "日", expr);
        parseField(parts[3], 1, 12, cron.months, "月", expr);
        parseField(parts[4], 0, 7, cron.weekdays, "周", expr);
        cron.domWildcard = "*".equals(parts[2].trim());
        cron.dowWildcard = "*".equals(parts[4].trim());
        return cron;
    }

    /**
     * 计算严格晚于 base 的下一次命中时间（秒固定为 0）。
     *
     * @param base 基准时间
     * @return 下一次命中时间；5 年内没有命中返回 null
     */
    public LocalDateTime next(LocalDateTime base) {
        LocalDateTime limit = base.plusYears(MAX_SEARCH_YEARS);
        LocalDateTime candidate = base.withSecond(0).withNano(0).plusMinutes(1);
        while (!candidate.isAfter(limit)) {
            if (!months[candidate.getMonthValue()]) {
                candidate = candidate.withDayOfMonth(1).plusMonths(1).withHour(0).withMinute(0);
                continue;
            }
            if (!dayMatches(candidate)) {
                candidate = candidate.plusDays(1).withHour(0).withMinute(0);
                continue;
            }
            if (!hours[candidate.getHour()]) {
                candidate = candidate.plusHours(1).withMinute(0);
                continue;
            }
            if (!minutes[candidate.getMinute()]) {
                candidate = candidate.plusMinutes(1);
                continue;
            }
            return candidate;
        }
        return null;
    }

    /** 日与周的匹配：两者都受限时取“或”，只有一个受限时只看那一个。 */
    private boolean dayMatches(LocalDateTime time) {
        boolean dom = days[time.getDayOfMonth()];
        boolean dow = weekdays[time.getDayOfWeek().getValue() % 7];
        if (domWildcard && dowWildcard) {
            return true;
        }
        if (domWildcard) {
            return dow;
        }
        if (dowWildcard) {
            return dom;
        }
        return dom || dow;
    }

    private static void parseField(String field, int min, int max, boolean[] target,
                                   String name, String fullExpr) {
        String[] items = field.trim().split(",", -1);
        for (String raw : items) {
            String item = raw.trim();
            if (item.isEmpty() || !item.matches("[0-9*/-]+")) {
                throw invalid(name, fullExpr);
            }
            String[] stepParts = item.split("/", -1);
            if (stepParts.length > 2) {
                throw invalid(name, fullExpr);
            }
            int step = 1;
            if (stepParts.length == 2) {
                step = parseInt(stepParts[1], name, fullExpr);
                if (step <= 0) {
                    throw invalid(name, fullExpr);
                }
            }

            String base = stepParts[0];
            int start;
            int end;
            if ("*".equals(base)) {
                start = min;
                end = max;
            } else if (base.contains("-")) {
                String[] range = base.split("-", -1);
                if (range.length != 2) {
                    throw invalid(name, fullExpr);
                }
                start = parseInt(range[0], name, fullExpr);
                end = parseInt(range[1], name, fullExpr);
                if (start > end) {
                    throw invalid(name, fullExpr);
                }
            } else {
                start = parseInt(base, name, fullExpr);
                end = (stepParts.length == 2) ? max : start;
            }

            if (start < min || end > max) {
                throw invalid(name, fullExpr);
            }
            for (int v = start; v <= end; v += step) {
                target[v] = true;
                if (max == 7 && v == 7) {
                    target[0] = true;   // 7 与 0 都表示周日
                }
            }
        }
    }

    private static int parseInt(String text, String name, String fullExpr) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw invalid(name, fullExpr);
        }
    }

    private static BizException invalid(String name, String fullExpr) {
        return new BizException(422, "Cron 表达式非法（" + name + "）: " + fullExpr);
    }
}
