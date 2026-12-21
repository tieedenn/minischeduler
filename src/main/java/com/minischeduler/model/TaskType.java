package com.minischeduler.model;

/** 任务类型：决定用哪个执行器来执行任务。 */
public enum TaskType {
    /** 执行系统命令（Windows 用 cmd /c，Linux/macOS 用 sh -c）。 */
    SHELL,
    /** 发送 HTTP 请求，2xx 视为成功。 */
    HTTP,
    /** 内置演示任务：PRINT:文本、SLEEP:毫秒、FAIL:文本。 */
    BUILTIN
}
