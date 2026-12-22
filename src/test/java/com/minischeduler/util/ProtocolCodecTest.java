package com.minischeduler.util;

import com.minischeduler.exception.BizException;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * UT05：Socket 协议编解码单元测试（不连数据库）。
 */
public class ProtocolCodecTest {

    @Test
    public void test_escape_roundTrip_specialChars() {
        String value = "a|b\\c\nd=e";
        String encoded = ProtocolCodec.escape(value);
        assertEquals("a\\|b\\\\c\\nd=e", encoded);
        assertEquals(value, ProtocolCodec.unescape(encoded));
    }

    @Test
    public void test_request_roundTrip_withPipeBackslashNewline() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("name", "备份|每日");
        params.put("params", "echo a\\b\necho c");
        params.put("timeout", "30");

        String line = ProtocolCodec.encodeRequest("TASK_ADD", params);
        assertFalse("编码后的请求不能包含裸换行", line.contains("\n"));
        assertTrue("竖线必须被转义", line.contains("\\|"));

        ProtocolCodec.Request parsed = ProtocolCodec.parseRequest(line);
        assertEquals("TASK_ADD", parsed.getCommand());
        assertEquals("备份|每日", parsed.get("name"));
        assertEquals("echo a\\b\necho c", parsed.get("params"));
        assertEquals("30", parsed.get("timeout"));
    }

    @Test
    public void test_request_emptyValueAndNoParams() {
        ProtocolCodec.Request ping = ProtocolCodec.parseRequest("PING");
        assertEquals("PING", ping.getCommand());
        assertTrue(ping.getParams().isEmpty());

        ProtocolCodec.Request req = ProtocolCodec.parseRequest("TASK_ADD|name=|tags=");
        assertTrue(req.has("name"));
        assertEquals("", req.get("name"));
        assertEquals("", req.get("tags"));
    }

    @Test
    public void test_response_okMultiRows_roundTrip() throws IOException {
        Map<String, String> row1 = new LinkedHashMap<>();
        row1.put("id", "12");
        row1.put("output", "第一行\n第二行|带竖线");
        Map<String, String> row2 = new LinkedHashMap<>();
        row2.put("id", "13");
        row2.put("errorMsg", "a\\b");

        String text = ProtocolCodec.encodeResponse(ProtocolCodec.Response.ok(List.of(row1, row2)));
        assertTrue(text.startsWith("OK|2\n"));

        ProtocolCodec.Response response = ProtocolCodec.parseResponse(
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
        assertTrue(response.isOk());
        assertEquals(2, response.getRows().size());
        assertEquals("第一行\n第二行|带竖线", response.getRows().get(0).get("output"));
        assertEquals("a\\b", response.getRows().get(1).get("errorMsg"));
    }

    @Test
    public void test_response_err_roundTrip() throws IOException {
        String text = ProtocolCodec.encodeResponse(
                ProtocolCodec.Response.err(422, "依赖成环: 1 -> 2 | 3\n结束"));
        ProtocolCodec.Response response = ProtocolCodec.parseResponse(
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
        assertFalse(response.isOk());
        assertEquals(422, response.getCode());
        assertEquals("依赖成环: 1 -> 2 | 3\n结束", response.getMessage());
    }

    @Test
    public void test_parseRequest_unknownCommand_throws400() {
        BizException e = assertThrows(BizException.class,
                () -> ProtocolCodec.parseRequest("NOPE|a=1"));
        assertEquals(400, e.getCode());
    }

    @Test
    public void test_parseRequest_badSegment_throws400() {
        BizException e = assertThrows(BizException.class,
                () -> ProtocolCodec.parseRequest("LOGIN|username"));
        assertEquals(400, e.getCode());
    }

    @Test
    public void test_parseResponse_truncatedRows_throwsIOException() {
        String text = "OK|2\nid=1\n";
        assertThrows(IOException.class, () -> ProtocolCodec.parseResponse(
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8))));
    }
}
