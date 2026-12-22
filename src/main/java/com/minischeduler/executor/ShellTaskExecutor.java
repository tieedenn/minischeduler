package com.minischeduler.executor;

import com.minischeduler.model.TaskType;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * SHELL 任务执行器：把 params 当作系统命令执行。
 *
 * <p>Windows 使用 {@code cmd /c}，其他系统使用 {@code sh -c}；标准错误合并到标准输出。
 * Windows 下子进程输出按 GBK 解码，避免中文乱码；退出码 0 视为成功，其余为失败。
 */
public class ShellTaskExecutor extends AbstractTaskExecutor {

    private static final boolean WINDOWS =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

    @Override
    public TaskType type() {
        return TaskType.SHELL;
    }

    @Override
    protected ExecResult doExecute(TaskContext ctx) throws Exception {
        String command = ctx.getTask().getParams();
        if (command == null || command.isBlank()) {
            return ExecResult.failed("SHELL 命令为空", 1);
        }

        ProcessBuilder builder = WINDOWS
                ? new ProcessBuilder("cmd", "/c", command)
                : new ProcessBuilder("sh", "-c", command);
        builder.redirectErrorStream(true);

        Process process = builder.start();
        // 登记子进程，超时线程调用 TaskContext.cancel() 时会 destroyForcibly
        ctx.setProcess(process);
        try {
            String output = readOutput(process);
            int exitCode = process.waitFor();
            if (ctx.isTimedOut()) {
                ExecResult r = ExecResult.failed("任务超时被终止", exitCode);
                r.setOutput(output);
                return r;
            }
            if (exitCode == 0) {
                return ExecResult.success(output, 0);
            }
            ExecResult r = ExecResult.failed("命令退出码非 0: " + exitCode, exitCode);
            r.setOutput(output);
            return r;
        } catch (InterruptedException e) {
            // 保留中断标记，并由 finally 结束子进程
            Thread.currentThread().interrupt();
            throw e;
        } finally {
            ctx.clearProcess(process);
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    /** 读取合并后的输出流；子进程被 destroyForcibly 后流关闭，会抛 IOException，由模板方法兜底。 */
    private String readOutput(Process process) throws IOException {
        byte[] bytes = process.getInputStream().readAllBytes();
        Charset charset = WINDOWS ? Charset.forName("GBK") : StandardCharsets.UTF_8;
        return new String(bytes, charset);
    }
}
