package com.minischeduler.schedule;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Cron 调度：每次由 {@link CronExpression#next(LocalDateTime)} 计算下一次命中时间。
 */
public class CronSchedule implements Schedule {

    private final CronExpression expression;

    public CronSchedule(CronExpression expression) {
        this.expression = Objects.requireNonNull(expression, "expression");
    }

    public CronSchedule(String expr) {
        this(CronExpression.parse(expr));
    }

    public CronExpression getExpression() {
        return expression;
    }

    @Override
    public LocalDateTime nextAfter(LocalDateTime base) {
        return expression.next(base);
    }
}
