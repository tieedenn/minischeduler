package com.minischeduler.executor;

import com.minischeduler.exception.BizException;
import com.minischeduler.model.TaskType;

/**
 * 执行器工厂：按任务类型返回对应的单例执行器，避免每次执行都创建新对象。
 */
public final class ExecutorFactory {

    private static final TaskExecutor SHELL = new ShellTaskExecutor();
    private static final TaskExecutor HTTP = new HttpTaskExecutor();
    private static final TaskExecutor BUILTIN = new BuiltinTaskExecutor();

    private ExecutorFactory() {
    }

    /**
     * 获取任务类型对应的执行器。
     *
     * @param type 任务类型
     * @return 对应的执行器单例
     * @throws BizException 任务类型为空时抛 400
     */
    public static TaskExecutor of(TaskType type) {
        if (type == null) {
            throw new BizException(400, "任务类型不能为空");
        }
        return switch (type) {
            case SHELL -> SHELL;
            case HTTP -> HTTP;
            case BUILTIN -> BUILTIN;
        };
    }
}
