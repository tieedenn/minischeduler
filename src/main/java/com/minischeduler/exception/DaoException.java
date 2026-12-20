package com.minischeduler.exception;

/**
 * 数据访问异常：DAO 层捕获 SQLException 后统一包装抛出。
 */
public class DaoException extends RuntimeException {

    public DaoException(String message, Throwable cause) {
        super(message, cause);
    }
}
