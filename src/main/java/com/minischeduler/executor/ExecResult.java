package com.minischeduler.executor;

import com.minischeduler.model.RunStatus;

/**
 * 一次执行尝试的结果，由执行器返回给执行服务，执行服务再据此更新 t_task_run。
 *
 * <p>执行器只表达 SUCCESS / FAILED 两种结果；TIMEOUT 由执行服务根据
 * {@link TaskContext#isTimedOut()} 判定并改写。
 */
public class ExecResult {

    private RunStatus status;      // SUCCESS 或 FAILED
    private Integer exitCode;      // 进程退出码 / BUILTIN 的 0 或 1；HTTP 不适用时为 null
    private String output;         // 标准输出摘要，最长 2000 字符
    private String errorMsg;       // 失败原因，最长 500 字符
    private long durationMs;       // 本次尝试耗时毫秒，由 AbstractTaskExecutor 统一填写

    public ExecResult() {
    }

    public ExecResult(RunStatus status, Integer exitCode, String output, String errorMsg, long durationMs) {
        this.status = status;
        this.exitCode = exitCode;
        this.output = output;
        this.errorMsg = errorMsg;
        this.durationMs = durationMs;
    }

    /** 成功且不关心退出码（如 HTTP 2xx）。 */
    public static ExecResult success(String output) {
        return new ExecResult(RunStatus.SUCCESS, null, output, null, 0);
    }

    /** 成功并带上退出码（SHELL 为 0，BUILTIN 为 0）。 */
    public static ExecResult success(String output, int exitCode) {
        return new ExecResult(RunStatus.SUCCESS, exitCode, output, null, 0);
    }

    /** 失败且不关心退出码（如执行异常）。 */
    public static ExecResult failed(String errorMsg) {
        return new ExecResult(RunStatus.FAILED, null, null, errorMsg, 0);
    }

    /** 失败并带上退出码（SHELL 非 0、BUILTIN FAIL 为 1）。 */
    public static ExecResult failed(String errorMsg, Integer exitCode) {
        return new ExecResult(RunStatus.FAILED, exitCode, null, errorMsg, 0);
    }

    /** 是否成功。 */
    public boolean isSuccess() {
        return status == RunStatus.SUCCESS;
    }

    public RunStatus getStatus() {
        return status;
    }

    public void setStatus(RunStatus status) {
        this.status = status;
    }

    public Integer getExitCode() {
        return exitCode;
    }

    public void setExitCode(Integer exitCode) {
        this.exitCode = exitCode;
    }

    public String getOutput() {
        return output;
    }

    public void setOutput(String output) {
        this.output = output;
    }

    public String getErrorMsg() {
        return errorMsg;
    }

    public void setErrorMsg(String errorMsg) {
        this.errorMsg = errorMsg;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(long durationMs) {
        this.durationMs = durationMs;
    }
}
