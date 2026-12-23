package com.minischeduler.client;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 客户端卡片渲染器单元测试：验证显示宽度计算、ANSI 忽略、字段对齐、两列对齐与长文本折行。
 */
public class CardRendererTest {

    @Test
    public void test_displayWidth_chineseCountsAsTwo() {
        assertEquals(0, CardRenderer.displayWidth(""));
        assertEquals(4, CardRenderer.displayWidth("abcd"));
        assertEquals(4, CardRenderer.displayWidth("中文"));
        assertEquals(6, CardRenderer.displayWidth("a中文b"));
        // ANSI 颜色转义序列不占宽度
        assertEquals(4, CardRenderer.displayWidth(Ansi.green("中文")));
    }

    @Test
    public void test_stripAnsi_removesColorCodes() {
        assertEquals("成功", CardRenderer.stripAnsi(Ansi.green("成功")));
        assertEquals("abc", CardRenderer.stripAnsi("abc"));
    }

    @Test
    public void test_fields_sameLabelWidthAlignsValues() {
        String text = CardRenderer.stripAnsi(CardRenderer.fields(List.of(
                new String[]{"类型", "BUILTIN"},
                new String[]{"调度", "DAILY 09:00"},
                new String[]{"状态", "启用"})));

        String[] lines = text.split("\n");
        assertEquals(3, lines.length);
        // 每行标签都是 2 个中文字，值应出现在同一个字符下标
        int valueIndex = lines[0].indexOf("BUILTIN");
        assertTrue(valueIndex > 0);
        assertEquals(valueIndex, lines[1].indexOf("DAILY 09:00"));
        assertEquals(valueIndex, lines[2].indexOf("启用"));
    }

    @Test
    public void test_fields_coloredValuesKeepAlignment() {
        String text = CardRenderer.stripAnsi(CardRenderer.fields(List.of(
                new String[]{"状态", Ansi.green("SUCCESS")},
                new String[]{"类型", Ansi.cyan("SHELL")})));

        String[] lines = text.split("\n");
        int first = lines[0].indexOf("SUCCESS");
        int second = lines[1].indexOf("SHELL");
        assertEquals(first, second);
    }

    @Test
    public void test_fields_mixedLabelWidthsPadWithSpaces() {
        String text = CardRenderer.stripAnsi(CardRenderer.fields(List.of(
                new String[]{"类型", "A"},
                new String[]{"触发方式", "B"})));
        String[] lines = text.split("\n");
        // 4 个中文字的标签宽 8，2 个中文字的标签补空格后值也在同一显示列（2 + 标签列 + 2）
        assertEquals(12, CardRenderer.displayWidth(lines[0].substring(0, lines[0].indexOf('A'))));
        assertEquals(12, CardRenderer.displayWidth(lines[1].substring(0, lines[1].indexOf('B'))));
    }

    @Test
    public void test_columns_asciiFirstColumnAligned() {
        String text = CardRenderer.stripAnsi(CardRenderer.columns(List.of(
                new String[]{"register", "注册新用户"},
                new String[]{"task list", "查看任务列表"},
                new String[]{"dep remove <taskId> <prereqId>", "移除前置依赖"})));

        String[] lines = text.split("\n");
        int idx = lines[0].indexOf("注册新用户");
        assertTrue(idx > 0);
        assertEquals(idx, lines[1].indexOf("查看任务列表"));
        assertEquals(idx, lines[2].indexOf("移除前置依赖"));
    }

    @Test
    public void test_columns_longSecondColumnWrapsWithIndent() {
        String longText = "这是一段很长很长的说明文字，用来验证超宽时会自动折行，"
                + "并且续行缩进到第二列起始位置，同时保证折行后文字内容一个都不会丢失，"
                + "即使句子跨越了很多个显示列也能正常排版";
        String text = CardRenderer.stripAnsi(CardRenderer.columns(
                List.<String[]>of(new String[]{"--schedule", longText})));

        String[] lines = text.split("\n");
        assertTrue("长说明应折成多行", lines.length > 1);
        for (String line : lines) {
            assertTrue("每行宽度应不超过最大宽度: " + line,
                    CardRenderer.displayWidth(line) <= CardRenderer.DEFAULT_MAX_WIDTH);
        }
        // 续行缩进与第一行的说明列起始位置一致
        int start = lines[0].indexOf("这");
        for (int i = 1; i < lines.length; i++) {
            assertTrue("续行应缩进到说明列: " + lines[i], lines[i].startsWith(" ".repeat(start)));
        }
        // 折行后内容不丢失
        String joined = String.join("", lines).replaceAll("\\s+", "");
        assertTrue(joined.contains(longText.replaceAll("\\s+", "")));
    }

    @Test
    public void test_card_containsHeaderAndFields() {
        String text = CardRenderer.stripAnsi(CardRenderer.card(
                "#12  每日备份  [SHELL]",
                List.<String[]>of(new String[]{"状态", "启用"})));

        String[] lines = text.split("\n");
        assertEquals(2, lines.length);
        assertEquals("#12  每日备份  [SHELL]", lines[0]);
        assertTrue(lines[1].contains("状态"));
        assertTrue(lines[1].contains("启用"));
    }

    @Test
    public void test_fields_nullAndNewlineAreSafe() {
        String text = CardRenderer.stripAnsi(CardRenderer.fields(
                List.<String[]>of(new String[]{"参数", null})));

        assertEquals(1, text.split("\n").length);
        assertTrue(text.contains("参数"));
    }
}
