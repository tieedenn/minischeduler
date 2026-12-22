package com.minischeduler.schedule;

import com.minischeduler.exception.BizException;
import org.junit.Test;

import java.time.LocalDateTime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

/**
 * UT01：CronExpression 单元测试（不连数据库）。
 */
public class CronExpressionTest {

    private static LocalDateTime at(int y, int mo, int d, int h, int mi, int s) {
        return LocalDateTime.of(y, mo, d, h, mi, s);
    }

    private static void assertInvalid(String expr) {
        BizException e = assertThrows("应拒绝非法表达式: " + expr,
                BizException.class, () -> CronExpression.parse(expr));
        assertEquals(422, e.getCode());
    }

    @Test
    public void test_everyFiveMinutes_returnsNextMultiple() {
        CronExpression cron = CronExpression.parse("*/5 * * * *");

        assertEquals(at(2026, 1, 1, 10, 5, 0), cron.next(at(2026, 1, 1, 10, 2, 30)));
        // 刚好命中当前分钟时，下一次必须严格晚于基准时间
        assertEquals(at(2026, 1, 1, 10, 10, 0), cron.next(at(2026, 1, 1, 10, 5, 0)));
        assertEquals(at(2026, 1, 1, 10, 5, 0), cron.next(at(2026, 1, 1, 10, 4, 59)));
    }

    @Test
    public void test_dailyAtTwo_rollsOverToNextDay() {
        CronExpression cron = CronExpression.parse("0 2 * * *");

        assertEquals(at(2026, 1, 1, 2, 0, 0), cron.next(at(2026, 1, 1, 1, 59, 59)));
        assertEquals(at(2026, 1, 2, 2, 0, 0), cron.next(at(2026, 1, 1, 2, 0, 0)));
    }

    @Test
    public void test_workdaysAt830_skipsWeekend() {
        CronExpression cron = CronExpression.parse("30 8 * * 1-5");
        // 2026-01-02 是周五，下一次命中应为周一 2026-01-05 08:30
        assertEquals(at(2026, 1, 5, 8, 30, 0), cron.next(at(2026, 1, 2, 9, 0, 0)));
    }

    @Test
    public void test_feb29_onlyLeapYear() {
        CronExpression cron = CronExpression.parse("0 0 29 2 *");
        assertEquals(at(2028, 2, 29, 0, 0, 0), cron.next(at(2026, 12, 22, 10, 0, 0)));
    }

    @Test
    public void test_crossMonthAndYear() {
        CronExpression cron = CronExpression.parse("0 0 1 * *");
        assertEquals(at(2027, 1, 1, 0, 0, 0), cron.next(at(2026, 12, 31, 12, 0, 0)));
    }

    @Test
    public void test_dayOfMonthOrDayOfWeek_bothRestricted() {
        // 日=1 或 周=1（周一）；2026-01-02 是周五，下一次应是周一 01-05
        CronExpression cron = CronExpression.parse("0 0 1 * 1");
        assertEquals(at(2026, 1, 5, 0, 0, 0), cron.next(at(2026, 1, 2, 0, 0, 0)));
    }

    @Test
    public void test_listRangeAndStep() {
        CronExpression cron = CronExpression.parse("0,30 8-10 */2 * *");
        assertEquals(at(2026, 1, 1, 8, 30, 0), cron.next(at(2026, 1, 1, 8, 29, 0)));
        assertEquals(at(2026, 1, 1, 9, 0, 0), cron.next(at(2026, 1, 1, 8, 30, 0)));

        CronExpression every15 = CronExpression.parse("*/15 * * * *");
        assertEquals(at(2026, 1, 1, 10, 15, 0), every15.next(at(2026, 1, 1, 10, 7, 0)));
    }

    @Test
    public void test_neverMatchWithinFiveYears_returnsNull() {
        // 2 月没有 31 日，5 年内不可能命中
        CronExpression cron = CronExpression.parse("0 0 31 2 *");
        assertNull(cron.next(at(2026, 1, 1, 0, 0, 0)));
    }

    @Test
    public void test_invalidExpressions_throwBizException422() {
        assertInvalid(null);
        assertInvalid("   ");
        assertInvalid("* * * *");          // 只有 4 段
        assertInvalid("60 * * * *");       // 分钟越界
        assertInvalid("* 24 * * *");       // 小时越界
        assertInvalid("* * 32 * *");       // 日越界
        assertInvalid("* * * 13 *");       // 月越界
        assertInvalid("* * * * 8");        // 周越界
        assertInvalid("*/0 * * * *");      // 步长必须大于 0
        assertInvalid("10-5 * * * *");     // 范围起点大于终点
        assertInvalid("abc * * * *");      // 不支持字母
        assertInvalid("1-5/2, * * * *");   // 空列表项
    }
}
