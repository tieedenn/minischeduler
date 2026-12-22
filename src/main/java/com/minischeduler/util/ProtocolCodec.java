package com.minischeduler.util;

import com.minischeduler.exception.BizException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Socket 文本协议编解码工具（规格书第 6 章）。
 *
 * <p>帧格式：一条消息占一行，以 \n 结束，UTF-8 编码，单帧不超过 65536 字节。
 * 请求：{@code CMD|k1=v1|k2=v2}；响应：{@code OK|行数} 后跟若干 {@code k=v|k=v} 行，
 * 或 {@code ERR|错误码|错误信息}。
 *
 * <p>转义规则：字段值中的反斜杠写成 {@code \\}，竖线写成 {@code \|}，换行写成 {@code \n}；
 * 解析时按“未转义的竖线”分割，按“第一个未转义的等号”切分键和值。
 *
 * <p>该类只做文本编解码，不依赖数据库与业务 Service，客户端和服务端共享。
 */
public final class ProtocolCodec {

    /** 单帧最大字节数。 */
    public static final int MAX_FRAME_BYTES = 65536;

    /** 协议支持的全部命令，用于识别未知命令。 */
    public static final Set<String> COMMANDS = Set.of(
            "PING", "REGISTER", "LOGIN", "LOGOUT", "WHOAMI", "QUIT",
            "TASK_ADD", "TASK_UPDATE", "TASK_ENABLE", "TASK_DISABLE", "TASK_DELETE",
            "TASK_LIST", "TASK_GET", "TASK_RUN",
            "RUN_LIST", "RUN_GET",
            "DEP_ADD", "DEP_REMOVE", "TAG_LIST");

    private ProtocolCodec() {
    }

    /* ===================== 协议对象 ===================== */

    /** 一条解析后的请求：命令名 + 参数表（保持插入顺序）。 */
    public static final class Request {
        private final String command;
        private final Map<String, String> params;

        public Request(String command, Map<String, String> params) {
            this.command = command;
            this.params = params == null
                    ? new LinkedHashMap<>()
                    : new LinkedHashMap<>(params);
        }

        public String getCommand() {
            return command;
        }

        public Map<String, String> getParams() {
            return Collections.unmodifiableMap(params);
        }

        public String get(String key) {
            return params.get(key);
        }

        public boolean has(String key) {
            return params.containsKey(key);
        }
    }

    /** 一条响应：成功时携带若干行 key=value，失败时携带错误码与错误信息。 */
    public static final class Response {
        private final boolean ok;
        private final int code;
        private final String message;
        private final List<Map<String, String>> rows;

        private Response(boolean ok, int code, String message, List<Map<String, String>> rows) {
            this.ok = ok;
            this.code = code;
            this.message = message;
            this.rows = rows == null ? List.of() : rows;
        }

        public static Response ok() {
            return new Response(true, 0, null, List.of());
        }

        public static Response ok(Map<String, String> row) {
            return new Response(true, 0, null, List.of(row));
        }

        public static Response ok(List<Map<String, String>> rows) {
            return new Response(true, 0, null, rows);
        }

        public static Response err(int code, String message) {
            return new Response(false, code, message, List.of());
        }

        public boolean isOk() {
            return ok;
        }

        public int getCode() {
            return code;
        }

        public String getMessage() {
            return message;
        }

        public List<Map<String, String>> getRows() {
            return rows;
        }
    }

    /* ===================== 请求编解码 ===================== */

    /**
     * 把命令与参数编码成一行请求文本（不含末尾换行）。
     * 参数为 null 或空串时按空值编码为 {@code k=}。
     */
    public static String encodeRequest(String command, Map<String, String> params) {
        if (command == null || command.isBlank()) {
            throw new IllegalArgumentException("命令不能为空");
        }
        StringBuilder sb = new StringBuilder(command);
        if (params != null) {
            for (Map.Entry<String, String> entry : params.entrySet()) {
                sb.append('|')
                        .append(entry.getKey())
                        .append('=')
                        .append(escape(entry.getValue()));
            }
        }
        return sb.toString();
    }

    /**
     * 解析一行请求文本。
     *
     * @throws BizException 空行、未知命令或帧格式非法时抛 400
     */
    public static Request parseRequest(String line) {
        if (line == null || line.isBlank()) {
            throw new BizException(400, "请求不能为空");
        }
        String trimmed = line.trim();
        List<String> segments = splitUnescaped(trimmed, '|');
        String command = unescape(segments.get(0)).trim();
        if (command.isEmpty()) {
            throw new BizException(400, "缺少命令名");
        }
        if (!COMMANDS.contains(command)) {
            throw new BizException(400, "未知命令: " + command);
        }
        Map<String, String> params = new LinkedHashMap<>();
        for (int i = 1; i < segments.size(); i++) {
            String segment = segments.get(i);
            int eq = indexOfUnescaped(segment, '=');
            if (eq <= 0) {
                throw new BizException(400, "帧格式非法，参数应为 key=value: " + segment);
            }
            String key = unescape(segment.substring(0, eq)).trim();
            String value = unescape(segment.substring(eq + 1));
            if (key.isEmpty()) {
                throw new BizException(400, "帧格式非法，参数名不能为空");
            }
            params.put(key, value);
        }
        return new Request(command, params);
    }

    /* ===================== 响应编解码 ===================== */

    /** 把响应编码成完整文本（每行以 \n 结束）。 */
    public static String encodeResponse(Response response) {
        StringBuilder sb = new StringBuilder();
        if (response.isOk()) {
            sb.append("OK|").append(response.getRows().size()).append('\n');
            for (Map<String, String> row : response.getRows()) {
                sb.append(encodeFields(row)).append('\n');
            }
        } else {
            sb.append("ERR|").append(response.getCode()).append('|')
                    .append(escape(response.getMessage() == null ? "" : response.getMessage()))
                    .append('\n');
        }
        return sb.toString();
    }

    /**
     * 从输入流读取并解析一条响应。
     *
     * @throws IOException 连接关闭、帧超长或响应格式非法
     */
    public static Response parseResponse(InputStream in) throws IOException {
        String first = readLine(in);
        if (first == null) {
            throw new IOException("连接已关闭，未收到响应");
        }
        List<String> segments = splitUnescaped(first.trim(), '|');
        String tag = segments.isEmpty() ? "" : unescape(segments.get(0));
        if ("OK".equals(tag)) {
            if (segments.size() < 2) {
                throw new IOException("响应格式非法，缺少行数: " + first);
            }
            int rowCount;
            try {
                rowCount = Integer.parseInt(unescape(segments.get(1)).trim());
            } catch (NumberFormatException e) {
                throw new IOException("响应格式非法，行数不是整数: " + first);
            }
            if (rowCount < 0) {
                throw new IOException("响应格式非法，行数为负: " + first);
            }
            List<Map<String, String>> rows = new ArrayList<>(rowCount);
            for (int i = 0; i < rowCount; i++) {
                String rowLine = readLine(in);
                if (rowLine == null) {
                    throw new IOException("响应提前结束，期望 " + rowCount + " 行，实际 " + i + " 行");
                }
                rows.add(parseFields(rowLine));
            }
            return Response.ok(rows);
        }
        if ("ERR".equals(tag)) {
            if (segments.size() < 2) {
                throw new IOException("错误响应格式非法: " + first);
            }
            int code;
            try {
                code = Integer.parseInt(unescape(segments.get(1)).trim());
            } catch (NumberFormatException e) {
                throw new IOException("错误响应码不是整数: " + first);
            }
            String message = segments.size() >= 3 ? unescape(segments.get(2)) : "";
            return Response.err(code, message);
        }
        throw new IOException("未知响应类型: " + first);
    }

    /* ===================== 行读取 ===================== */

    /**
     * 按字节读取一行（以 \n 结束），最多读取 {@link #MAX_FRAME_BYTES} 字节。
     * 返回内容不含末尾的 \n 与 \r；流结束时返回 null（若已有部分数据则返回已读内容）。
     *
     * @throws IOException 帧超过最大长度时抛出
     */
    public static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(128);
        int b;
        boolean any = false;
        while ((b = in.read()) != -1) {
            any = true;
            if (b == '\n') {
                break;
            }
            if (buffer.size() >= MAX_FRAME_BYTES) {
                throw new IOException("协议帧超过最大长度 " + MAX_FRAME_BYTES + " 字节");
            }
            buffer.write(b);
        }
        if (!any) {
            return null;
        }
        byte[] bytes = buffer.toByteArray();
        int len = bytes.length;
        if (len > 0 && bytes[len - 1] == '\r') {
            len--;
        }
        return new String(bytes, 0, len, StandardCharsets.UTF_8);
    }

    /* ===================== 转义与切分 ===================== */

    /** 转义字段值：\ → \\，| → \|，换行 → \n，回车 → \r。 */
    public static String escape(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '|' -> sb.append("\\|");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 反转义字段值：\\ → \，\| → |，\n → 换行，\r → 回车。 */
    public static String unescape(String value) {
        if (value == null || value.indexOf('\\') < 0) {
            return value;
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' && i + 1 < value.length()) {
                char next = value.charAt(++i);
                switch (next) {
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case '\\' -> sb.append('\\');
                    case '|' -> sb.append('|');
                    case '=' -> sb.append('=');
                    default -> sb.append(next);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 按未转义的 delimiter 切分，保留每段中的转义序列不处理。 */
    private static List<String> splitUnescaped(String text, char delimiter) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()) {
                current.append(c).append(text.charAt(++i));
            } else if (c == delimiter) {
                parts.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        parts.add(current.toString());
        return parts;
    }

    /** 找到第一个未转义的 target 下标；找不到返回 -1。 */
    private static int indexOfUnescaped(String text, char target) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()) {
                i++;
            } else if (c == target) {
                return i;
            }
        }
        return -1;
    }

    /** 把一行 k=v|k=v 解析成有序 Map。 */
    private static Map<String, String> parseFields(String line) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (line == null || line.isEmpty()) {
            return fields;
        }
        for (String segment : splitUnescaped(line, '|')) {
            int eq = indexOfUnescaped(segment, '=');
            if (eq < 0) {
                // 没有等号的字段按“键名 + 空值”处理，保证解码尽量宽容
                fields.put(unescape(segment), "");
            } else {
                fields.put(unescape(segment.substring(0, eq)), unescape(segment.substring(eq + 1)));
            }
        }
        return fields;
    }

    /** 把一行字段编码成 k=v|k=v。 */
    private static String encodeFields(Map<String, String> row) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, String> entry : row.entrySet()) {
            if (!first) {
                sb.append('|');
            }
            first = false;
            sb.append(entry.getKey()).append('=').append(escape(entry.getValue()));
        }
        return sb.toString();
    }
}
