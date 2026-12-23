package com.minischeduler.client;

/**
 * 控制台 ANSI 颜色与样式工具。
 *
 * <p>IntelliJ IDEA 控制台与常见终端都支持 ANSI 转义序列。如果控制台不显示颜色，
 * 可通过环境变量 {@code NO_COLOR} 或 JVM 参数 {@code -Dminischeduler.color=false} 关闭，
 * 关闭后所有样式方法原样返回文本，不影响内容与表格对齐。
 */
final class Ansi {

    static final String RESET = "\u001B[0m";

    private static final String BOLD = "\u001B[1m";
    private static final String RED = "\u001B[31m";
    private static final String GREEN = "\u001B[32m";
    private static final String YELLOW = "\u001B[33m";
    private static final String BLUE = "\u001B[34m";
    private static final String MAGENTA = "\u001B[35m";
    private static final String CYAN = "\u001B[36m";
    private static final String GRAY = "\u001B[90m";
    private static final String BOLD_CYAN = "\u001B[1;36m";
    private static final String BOLD_GREEN = "\u001B[1;32m";
    private static final String BOLD_RED = "\u001B[1;31m";

    private static final boolean ENABLED = initEnabled();

    private Ansi() {
    }

    private static boolean initEnabled() {
        if (System.getenv("NO_COLOR") != null) {
            return false;
        }
        String prop = System.getProperty("minischeduler.color");
        if (prop != null && ("false".equalsIgnoreCase(prop) || "0".equals(prop))) {
            return false;
        }
        return true;
    }

    static boolean enabled() {
        return ENABLED;
    }

    private static String style(String code, String text) {
        if (!ENABLED || text == null || text.isEmpty()) {
            return text == null ? "" : text;
        }
        return code + text + RESET;
    }

    static String bold(String text) {
        return style(BOLD, text);
    }

    static String red(String text) {
        return style(RED, text);
    }

    static String green(String text) {
        return style(GREEN, text);
    }

    static String yellow(String text) {
        return style(YELLOW, text);
    }

    static String blue(String text) {
        return style(BLUE, text);
    }

    static String magenta(String text) {
        return style(MAGENTA, text);
    }

    static String cyan(String text) {
        return style(CYAN, text);
    }

    static String gray(String text) {
        return style(GRAY, text);
    }

    static String boldCyan(String text) {
        return style(BOLD_CYAN, text);
    }

    static String boldGreen(String text) {
        return style(BOLD_GREEN, text);
    }

    static String boldRed(String text) {
        return style(BOLD_RED, text);
    }
}
