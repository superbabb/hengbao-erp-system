package com.hengbao.common.exception;

/**
 * 携带可直接返回给调用方的业务错误消息。
 * @author pigzhu
 */
public class ServiceException extends RuntimeException {
    /**
     * 创建业务异常。
     * @param message 对调用方展示的错误消息
     */
    public ServiceException(String message) {
        super(message);
    }
}
