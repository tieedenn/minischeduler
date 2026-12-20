package com.minischeduler.exception;

/**
 * 业务异常：违反业务规则时抛出，携带错误码，由服务端控制层统一转换为 ERR|code|msg 响应。
 *
 * <p>错误码约定：400 参数不合法、401 未登录或密码错误、403 越权、
 * 404 资源不存在、409 冲突（重名/正在执行）、422 业务规则不满足。
 */
public class BizException extends RuntimeException {

    private final int code;

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
