package com.minischeduler.executor;

import com.minischeduler.model.TaskType;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

/**
 * HTTP 任务执行器：使用 JDK 自带的 {@link HttpClient} 发送请求。
 *
 * <p>params 支持两种格式：
 * <ul>
 *   <li>{@code URL}：按 GET 发送；</li>
 *   <li>{@code METHOD|URL|BODY}：METHOD 为 GET 或 POST，BODY 为 POST 请求体。</li>
 * </ul>
 * 响应状态码 2xx 视为成功；阻塞式 send 可被中断，超时由执行服务取消 Future 触发。
 */
public class HttpTaskExecutor extends AbstractTaskExecutor {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    @Override
    public TaskType type() {
        return TaskType.HTTP;
    }

    @Override
    protected ExecResult doExecute(TaskContext ctx) throws Exception {
        String params = ctx.getTask().getParams();
        if (params == null || params.isBlank()) {
            return ExecResult.failed("HTTP 参数为空");
        }

        String method = "GET";
        String url;
        String body = null;
        String trimmed = params.trim();
        if (trimmed.contains("|")) {
            String[] parts = trimmed.split("\\|", 3);
            if (parts.length < 2) {
                return ExecResult.failed("HTTP 参数格式错误，应为 METHOD|URL|BODY");
            }
            method = parts[0].trim().toUpperCase();
            url = parts[1].trim();
            body = parts.length > 2 ? parts[2] : "";
        } else {
            url = trimmed;
        }

        if (!"GET".equals(method) && !"POST".equals(method)) {
            return ExecResult.failed("HTTP 方法仅支持 GET/POST: " + method);
        }
        if (url.isEmpty()) {
            return ExecResult.failed("HTTP URL 为空");
        }

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url));
        if ("POST".equals(method)) {
            builder.header("Content-Type", "application/json; charset=UTF-8");
            builder.POST(HttpRequest.BodyPublishers.ofString(body == null ? "" : body, StandardCharsets.UTF_8));
        } else {
            builder.GET();
        }

        HttpResponse<String> response = CLIENT.send(builder.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        int status = response.statusCode();
        String responseBody = response.body();
        if (status >= 200 && status < 300) {
            return ExecResult.success(responseBody);
        }
        ExecResult r = ExecResult.failed("HTTP 状态码非 2xx: " + status);
        r.setOutput(responseBody);
        return r;
    }
}
