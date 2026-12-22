package com.minischeduler.executor;

/**
 * 执行器抽象基类（模板方法模式）：
 * 固定“计时 → 调 doExecute → 填耗时 → 截断输出 → 异常兜底”的流程，
 * 子类只需要实现 {@link #doExecute(TaskContext)} 这一件事。
 */
public abstract class AbstractTaskExecutor implements TaskExecutor {

    /** 输出摘要最大长度，与 t_task_run.output 的 VARCHAR(2000) 对应。 */
    public static final int MAX_OUTPUT_LENGTH = 2000;

    /**
     * 模板方法，final 防止子类改变统一的计时与异常处理逻辑。
     * 任何未捕获异常都会转成 FAILED 结果，而不是抛给线程池。
     */
    @Override
    public final ExecResult execute(TaskContext ctx) throws Exception {
        long start = System.currentTimeMillis();
        try {
            ExecResult r = doExecute(ctx);
            r.setDurationMs(System.currentTimeMillis() - start);
            r.setOutput(truncate(r.getOutput(), MAX_OUTPUT_LENGTH));
            return r;
        } catch (Exception e) {
            ExecResult r = ExecResult.failed("执行异常: " + e.getMessage());
            r.setDurationMs(System.currentTimeMillis() - start);
            return r;
        }
    }

    /** 子类实现真正的执行逻辑。 */
    protected abstract ExecResult doExecute(TaskContext ctx) throws Exception;

    /** 把字符串截断到不超过 max 个字符；null 原样返回。 */
    protected static String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max);
    }
}
