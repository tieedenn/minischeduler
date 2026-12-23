package com.minischeduler.client;

import java.util.ArrayList;
import java.util.List;

/**
 * 控制台卡片式渲染器：不依赖字体宽度的对齐方案。
 *
 * <p>为什么不用带竖线的表格：IDEA 默认控制台字体 JetBrains Mono 没有中文字形，
 * 中文由回退字体渲染，宽度不是英文的整数倍，按“中文 = 2 个英文”补空格竖线必然歪；
 * 改成全角字符 + 全角空格又会因为缺少 U+3000 字形显示成方块。
 *
 * <p>所以这里改为无边框卡片：
 * <ul>
 *   <li>{@link #fields(List)}：每行一个字段，标签列补齐后输出值；只要标签本身等宽
 *       （例如统一用 2 个中文字），值就从完全相同的字符位置开始，任何字体下都对齐；</li>
 *   <li>{@link #columns(List)}：两列文本，第一列必须是纯 ASCII（命令名、选项名），
 *       按字符数补齐，第二列起始位置严格一致；</li>
 *   <li>长文本按显示宽度折行并缩进到值列，折行时保留 ANSI 颜色。</li>
 * </ul>
 */
final class CardRenderer {

    /** 默认最大显示宽度（半角列数），超过后自动折行。 */
    static final int DEFAULT_MAX_WIDTH = 96;
    /** 值列最少保留宽度。 */
    private static final int MIN_VALUE_WIDTH = 20;

    private CardRenderer() {
    }

    /**
     * 渲染字段块：每行「标签  值」，标签列按显示宽度补齐，长值自动折行并对齐到值列。
     *
     * @param fields 每项为 {标签, 值}，值可以包含 ANSI 颜色
     */
    static String fields(List<String[]> fields) {
        int labelWidth = 0;
        for (String[] f : fields) {
            labelWidth = Math.max(labelWidth, displayWidth(f[0]));
        }
        int valueWidth = Math.max(MIN_VALUE_WIDTH, DEFAULT_MAX_WIDTH - 2 - labelWidth - 2);
        StringBuilder sb = new StringBuilder();
        for (String[] f : fields) {
            String label = f[0] == null ? "" : f[0];
            String value = clean(f.length > 1 ? f[1] : "");
            int pad = labelWidth - displayWidth(label);
            List<String> lines = wrap(value, valueWidth);
            sb.append("  ").append(Ansi.gray(label))
                    .append(" ".repeat(pad + 2))
                    .append(lines.get(0)).append('\n');
            String indent = " ".repeat(2 + labelWidth + 2);
            for (int i = 1; i < lines.size(); i++) {
                sb.append(indent).append(lines.get(i)).append('\n');
            }
        }
        return sb.toString();
    }

    /** 渲染卡片：标题行 + 字段块。 */
    static String card(String header, List<String[]> fields) {
        return header + "\n" + fields(fields);
    }

    /**
     * 渲染两列文本：第一列必须是纯 ASCII（或带 ANSI 颜色的 ASCII），按字符数补齐，
     * 第二列从同一列开始；第二列过长时折行并缩进到第二列起始位置。
     *
     * @param rows 每项为 {第一列, 第二列}
     */
    static String columns(List<String[]> rows) {
        int firstWidth = 0;
        for (String[] r : rows) {
            firstWidth = Math.max(firstWidth, stripAnsi(r[0]).length());
        }
        int secondWidth = Math.max(MIN_VALUE_WIDTH, DEFAULT_MAX_WIDTH - 2 - firstWidth - 2);
        StringBuilder sb = new StringBuilder();
        for (String[] r : rows) {
            String first = r[0] == null ? "" : r[0];
            String second = clean(r.length > 1 ? r[1] : "");
            int pad = firstWidth - stripAnsi(first).length();
            List<String> lines = wrap(second, secondWidth);
            sb.append("  ").append(Ansi.cyan(first))
                    .append(" ".repeat(pad + 2))
                    .append(lines.get(0)).append('\n');
            String indent = " ".repeat(2 + firstWidth + 2);
            for (int i = 1; i < lines.size(); i++) {
                sb.append(indent).append(lines.get(i)).append('\n');
            }
        }
        return sb.toString();
    }

    /** 文本清洗：null 转空串，换行/制表符转空格，避免破坏排版。 */
    private static String clean(String text) {
        if (text == null) {
            return "";
        }
        return text.replace('\r', ' ').replace('\n', ' ').replace('\t', ' ');
    }

    /**
     * 按显示宽度把文本折成多行，优先在空格处断行；折行时保留 ANSI 颜色
     * （行尾重置、下一行开头重新打开当前颜色）。
     */
    private static List<String> wrap(String text, int width) {
        List<String> result = new ArrayList<>();
        if (width <= 0 || displayWidth(text) <= width) {
            result.add(text);
            return result;
        }
        List<Glyph> glyphs = tokenize(text);
        String active = "";
        int i = 0;
        while (i < glyphs.size()) {
            int start = i;
            int w = 0;
            int lastSpace = -1;
            while (i < glyphs.size()) {
                Glyph g = glyphs.get(i);
                if (w + g.width > width) {
                    break;
                }
                if (g.cp == ' ') {
                    lastSpace = i;
                }
                w += g.width;
                i++;
            }
            if (i < glyphs.size() && lastSpace > start) {
                // 行内还有后续内容且存在空格：在最后一个空格处断行并丢弃该空格
                i = lastSpace + 1;
            } else if (i == start) {
                // 单个字符比整行还宽（极端情况），强制前进避免死循环
                i++;
            }
            StringBuilder line = new StringBuilder();
            if (!active.isEmpty()) {
                line.append(active);
            }
            for (int k = start; k < i; k++) {
                Glyph g = glyphs.get(k);
                line.append(g.prefix);
                active = applySgr(active, g.prefix);
                line.appendCodePoint(g.cp);
                active = applySgr(active, g.trailing);
                line.append(g.trailing);
            }
            if (!active.isEmpty()) {
                line.append(Ansi.RESET);
            }
            result.add(line.toString());
        }
        return result;
    }

    /** 折行的最小单元：一个可见字符及它前后的 ANSI 转义序列。 */
    private static final class Glyph {
        final String prefix;
        final int cp;
        final String trailing;
        final int width;

        Glyph(String prefix, int cp, String trailing, int width) {
            this.prefix = prefix;
            this.cp = cp;
            this.trailing = trailing;
            this.width = width;
        }
    }

    /** 把文本拆成字符单元，ANSI 转义序列挂到相邻字符上（不单独占宽度）。 */
    private static List<Glyph> tokenize(String text) {
        List<Glyph> glyphs = new ArrayList<>();
        StringBuilder pending = new StringBuilder();
        for (int i = 0; i < text.length(); ) {
            char ch = text.charAt(i);
            if (ch == '\u001B') {
                int end = ansiEnd(text, i);
                pending.append(text, i, end);
                i = end;
                continue;
            }
            int cp = text.codePointAt(i);
            glyphs.add(new Glyph(pending.toString(), cp, "", codePointWidth(cp)));
            pending.setLength(0);
            i += Character.charCount(cp);
        }
        if (pending.length() > 0 && !glyphs.isEmpty()) {
            Glyph last = glyphs.remove(glyphs.size() - 1);
            glyphs.add(new Glyph(last.prefix, last.cp, pending.toString(), last.width));
        }
        return glyphs;
    }

    /** 把一段文本里出现的所有 SGR 序列依次作用到当前样式上，返回新的当前样式。 */
    private static String applySgr(String active, String seqs) {
        String current = active;
        int i = 0;
        while (i < seqs.length()) {
            int start = seqs.indexOf('\u001B', i);
            if (start < 0) {
                break;
            }
            int end = ansiEnd(seqs, start);
            String seq = seqs.substring(start, end);
            if (seq.endsWith("m")) {
                current = mergeSgr(current, seq);
            }
            i = end;
        }
        return current;
    }

    /** 合并 SGR 序列：遇到重置（0 或空参数）则清空，否则追加到当前样式。 */
    private static String mergeSgr(String active, String seq) {
        String body = seq.substring(2, Math.max(2, seq.length() - 1));
        if (body.isEmpty() || body.equals("0")) {
            return "";
        }
        return active + seq;
    }

    /** 返回从 start 处 ANSI 转义序列的结束下标（不含）；不是合法序列时至少前进 1 个字符。 */
    private static int ansiEnd(String text, int start) {
        int j = start + 1;
        if (j < text.length() && text.charAt(j) == '[') {
            j++;
            while (j < text.length() && text.charAt(j) != 'm') {
                j++;
            }
            return Math.min(j + 1, text.length());
        }
        return start + 1;
    }

    /** 去掉 ANSI 转义序列，得到纯文本（测试与宽度计算用）。 */
    static String stripAnsi(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); ) {
            char ch = text.charAt(i);
            if (ch == '\u001B') {
                i = ansiEnd(text, i);
                continue;
            }
            sb.append(ch);
            i++;
        }
        return sb.toString();
    }

    /** 计算字符串的显示宽度：中文、全角符号算 2，其他算 1，ANSI 转义序列算 0。 */
    static int displayWidth(String text) {
        if (text == null) {
            return 0;
        }
        int width = 0;
        for (int i = 0; i < text.length(); ) {
            char ch = text.charAt(i);
            if (ch == '\u001B') {
                i = ansiEnd(text, i);
                continue;
            }
            int cp = text.codePointAt(i);
            width += codePointWidth(cp);
            i += Character.charCount(cp);
        }
        return width;
    }

    /** 单个码点的显示宽度。 */
    private static int codePointWidth(int cp) {
        if (cp == 0 || cp < 32 || (cp >= 0x7F && cp < 0xA0)) {
            return 0;
        }
        if ((cp >= 0x0300 && cp <= 0x036F) || (cp >= 0xFE00 && cp <= 0xFE0F)) {
            return 0;
        }
        boolean wide = (cp >= 0x1100 && cp <= 0x115F)
                || cp == 0x2329 || cp == 0x232A
                || (cp >= 0x2E80 && cp <= 0xA4CF && cp != 0x303F)
                || (cp >= 0xAC00 && cp <= 0xD7A3)
                || (cp >= 0xF900 && cp <= 0xFAFF)
                || (cp >= 0xFE10 && cp <= 0xFE19)
                || (cp >= 0xFE30 && cp <= 0xFE6F)
                || (cp >= 0xFF00 && cp <= 0xFF60)
                || (cp >= 0xFFE0 && cp <= 0xFFE6)
                || (cp >= 0x1F300 && cp <= 0x1FAFF)
                || (cp >= 0x20000 && cp <= 0x3FFFD);
        return wide ? 2 : 1;
    }
}
