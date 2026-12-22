package com.minischeduler.schedule;

import com.minischeduler.exception.BizException;
import com.minischeduler.model.ScheduleType;
import com.minischeduler.model.Task;
import org.junit.Test;

import java.time.LocalDateTime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * UT02：Schedule 体系单元测试（不连数据库）。
 */
public class ScheduleTest {

    private static LocalDateTime at(int y, int mo, int d, int h, int mi, int s) {
        return LocalDateTime.of(y, mo, d, h, mi, s);
    }

    private static Task task(ScheduleType type, String expr) {
        Task task = new Task();
        task.setScheduleType(type);
        task.setScheduleExpr(expr);
        return task;
    }

    private static void assertFactoryInvalid(ScheduleType type, String expr) {
        BizException e = assertThrows(BizException.class, () -> ScheduleFactory.from(task(type, expr)));
        assertEquals(422, e.getCode());
    }

    @Test
    public void test_once_beforeAndAfterRunAt() {
        LocalDateTime runAt = at(2026, 12, 22, 12, 0, 0);
        OnceSchedule schedule = new OnceSchedule(runAt);

        assertEquals(runAt, schedule.nextAfter(at(2026, 12, 22, 11, 59, 59)));
        assertNull(schedule.nextAfter(runAt));
        assertNull(schedule.nextAfter(at(2026, 12, 22, 12, 0, 1)));
    }

    @Test
    public void test_fixedRate_addsInterval() {
        FixedRateSchedule schedule = new FixedRateSchedule(30);
        LocalDateTime base = at(2026, 1, 1, 0, 0, 0);
        assertEquals(at(2026, 1, 1, 0, 0, 30), schedule.nextAfter(base));
    }

    @Test
    public void test_daily_todayOrTomorrow() {
        DailySchedule schedule = new DailySchedule(3, 0);

        assertEquals(at(2026, 1, 1, 3, 0, 0), schedule.nextAfter(at(2026, 1, 1, 2, 59, 59)));
        assertEquals(at(2026, 1, 2, 3, 0, 0), schedule.nextAfter(at(2026, 1, 1, 3, 0, 0)));
        assertEquals(at(2026, 1, 2, 3, 0, 0), schedule.nextAfter(at(2026, 1, 1, 3, 0, 1)));
    }

    @Test
    public void test_factory_createsCorrectStrategies() {
        LocalDateTime base = at(2026, 1, 1, 10, 0, 0);

        assertTrue(ScheduleFactory.from(task(ScheduleType.ONCE, "2026-12-22 12:00:00")) instanceof OnceSchedule);
        assertEquals(at(2026, 1, 1, 10, 0, 30),
                ScheduleFactory.from(task(ScheduleType.FIXED_RATE, "30")).nextAfter(base));
        assertEquals(at(2026, 1, 2, 3, 0, 0),
                ScheduleFactory.from(task(ScheduleType.DAILY, "03:00")).nextAfter(base));
        assertEquals(at(2026, 1, 1, 10, 0, 30),
                ScheduleFactory.from(task(ScheduleType.DAILY, "10:00:30")).nextAfter(base));
        assertEquals(at(2026, 1, 1, 10, 5, 0),
                ScheduleFactory.from(task(ScheduleType.CRON, "*/5 * * * *")).nextAfter(base));
    }

    @Test
    public void test_factory_invalidExpr_throwsBizException422() {
        assertFactoryInvalid(ScheduleType.FIXED_RATE, "0");
        assertFactoryInvalid(ScheduleType.FIXED_RATE, "86401");
        assertFactoryInvalid(ScheduleType.FIXED_RATE, "abc");
        assertFactoryInvalid(ScheduleType.DAILY, "24:00");
        assertFactoryInvalid(ScheduleType.DAILY, "03:60");
        assertFactoryInvalid(ScheduleType.DAILY, "3:5");
        assertFactoryInvalid(ScheduleType.ONCE, "2026/01/01 00:00:00");
        assertFactoryInvalid(ScheduleType.ONCE, "2026-02-30 00:00:00");
        assertFactoryInvalid(ScheduleType.CRON, "bad cron");
        assertFactoryInvalid(ScheduleType.FIXED_RATE, "   ");
        assertFactoryInvalid(ScheduleType.FIXED_RATE, null);
    }
}
