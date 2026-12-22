package com.minischeduler.service;

import com.minischeduler.model.Task;
import com.minischeduler.model.TaskRun;

/**
 * 通知服务：最终失败后组装告警内容，并依次调用所有通知渠道。
 *
 * <p>告警阈值与静默期判定由 ExecutionService 完成，本服务只负责“发送”：
 * 通知内容包含任务名、执行记录 id、最终状态、尝试次数、错误摘要（≤200 字符）。
 */
public interface NotifyService {

    /**
     * 发送一次最终失败告警：逐个渠道调用 {@link com.minischeduler.notify.NotifyChannel#send}，
     * 单个渠道失败不影响其他渠道。
     *
     * @param task 失败的任务
     * @param run  最终失败（FAILED 或 TIMEOUT）的执行记录
     */
    void sendFailure(Task task, TaskRun run);
}
