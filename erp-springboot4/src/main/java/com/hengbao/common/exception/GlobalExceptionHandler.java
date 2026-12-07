package com.hengbao.common.exception;

import com.hengbao.common.AjaxResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 统一处理控制器异常，将业务失败和参数错误转换为接口响应。
 * @author pigzhu
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {
    /**
     * 将业务异常转换为失败响应。
     * @param exception 携带业务提示的异常
     * @return 包含业务异常消息的响应
     */
    @ExceptionHandler(ServiceException.class)
    public AjaxResult businessFailure(ServiceException exception) {
        return AjaxResult.error(exception.getMessage());
    }

    /**
     * 为请求绑定、反序列化和参数校验错误返回统一提示。
     * @return 参数错误响应
     */
    @ExceptionHandler({ServletRequestBindingException.class, HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class, MethodArgumentNotValidException.class})
    public AjaxResult invalidRequest() {
        return AjaxResult.error("请求参数有误");
    }

    /**
     * 为未匹配的接口返回统一错误体。
     *
     * @return HTTP 404 和业务错误提示
     */
    @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
    public ResponseEntity<AjaxResult> endpointNotFound() {
        return ResponseEntity.status(404).body(new AjaxResult(404, "接口不存在"));
    }

    /**
     * 为不支持的请求方法返回统一错误体。
     * @param exception 请求方法错误
     * @return HTTP 405 和业务错误提示
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<AjaxResult> methodNotAllowed(HttpRequestMethodNotSupportedException exception) {
        return ResponseEntity.status(405).headers(exception.getHeaders()).body(new AjaxResult(405, "请求方法不支持"));
    }

    /**
     * 记录未预期异常并返回通用系统错误，交由框架处理的异常原样抛出。
     * @param exception 请求处理异常
     * @return 通用系统错误响应
     * @throws Exception 发生权限拒绝或框架判定的客户端错误时抛出原异常
     */
    @ExceptionHandler(Exception.class)
    public AjaxResult unexpectedFailure(Exception exception) throws Exception {
        if (exception instanceof AccessDeniedException
                || (exception instanceof ErrorResponse error && error.getStatusCode().is4xxClientError())) {
            throw exception;
        }
        log.error("Unhandled ERP request failure", exception);
        return AjaxResult.error("系统异常，请稍后重试");
    }
}
