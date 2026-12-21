package com.minischeduler.model;

/** 单个通知渠道的发送结果。 */
public enum NotifyStatus {
    /** 该渠道发送成功。 */
    SUCCESS,
    /** 该渠道发送失败（例如写库异常），不影响其他渠道。 */
    FAILED
}
