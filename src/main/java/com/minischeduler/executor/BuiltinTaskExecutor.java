package com.minischeduler.executor;

import com.minischeduler.model.TaskType;

/**
 * 内置演示任务执行器，用于不依赖外部环境的功能演示与测试。
 *
 * <p>params 格式为“动作:参数”：
 * <ul>
 *   <li>{@code PRINT:文本}：把文本作为输出返回，SUCCESS，exitCode=0；</li>
 *   <li>{@code SLEEP:毫秒}：休眠指定毫秒，SUCCESS，exitCode=0；被中断时抛出 InterruptedException；</li>
 *   <li>{@code FAIL:文本}：把文本作为错误信息返回，FAILED，exitCode=1。</li>
 * </ul>
 */
public class BuiltinTaskExecutor extends AbstractTaskExecutor {

    @Override
    public TaskType type() {
        return TaskType.BUILTIN;
    }

    @Override
    protected ExecResult doExecute(TaskContext ctx) throws Exception {
        String params = ctx.getTask().getParams();
        if (params == null) {
            throw new IllegalArgumentException("BUILTIN 参数为空");
        }
        int colon = params.indexOf(':');
        if (colon < 0) {
            throw new IllegalArgumentException("BUILTIN 参数格式应为 动作:参数");
        }
        String action = params.substring(0, colon).trim().toUpperCase();
        String arg = params.substring(colon + 1);

        switch (action) {
            case "PRINT":
                return ExecResult.success(arg, 0);
            case "SLEEP": {
                long millis;
                try {
                    millis = Long.parseLong(arg.trim());
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("SLEEP 毫秒数非法: " + arg);
                }
                if (millis < 0) {
                    throw new IllegalArgumentException("SLEEP 毫秒数不能为负: " + arg);
                }
                Thread.sleep(millis);
                return ExecResult.success("", 0);
            }
            case "FAIL":
                return ExecResult.failed(arg, 1);
            default:
                throw new IllegalArgumentException("不支持的 BUILTIN 动作: " + action);
        }
    }
}
