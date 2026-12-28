package com.cg.cgaicodemother.exception;

import com.cg.cgaicodemother.common.Result;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * 全局异常处理器
 *
 * <p>把各处抛出的异常统一转换为 Result 结构返回，避免异常堆栈直接暴露给前端。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 业务异常：使用异常自带的错误码和信息 */
    @ExceptionHandler(BusinessException.class)
    public Result<Boolean> handleBusinessException(BusinessException e, HttpServletRequest request) {
        log.warn("业务异常, uri={}, code={}, message={}", request.getRequestURI(), e.getCode(), e.getMessage());
        return Result.error(e.getCode(), e.getMessage());
    }

    /** 请求参数缺失 */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public Result<Boolean> handleMissingParamException(MissingServletRequestParameterException e, HttpServletRequest request) {
        log.warn("请求参数缺失, uri={}, message={}", request.getRequestURI(), e.getMessage());
        return Result.error(ErrorCode.PARAMS_ERROR, "请求参数缺失: " + e.getParameterName());
    }

    /** 参数校验失败（@Valid / @Validated） */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<Boolean> handleValidException(MethodArgumentNotValidException e, HttpServletRequest request) {
        String message = e.getBindingResult().getFieldError() != null
                ? e.getBindingResult().getFieldError().getDefaultMessage()
                : ErrorCode.PARAMS_ERROR.getMessage();
        log.warn("参数校验失败, uri={}, message={}", request.getRequestURI(), message);
        return Result.error(ErrorCode.PARAMS_ERROR, message);
    }

    /** 表单/参数绑定校验失败 */
    @ExceptionHandler(BindException.class)
    public Result<Boolean> handleBindException(BindException e, HttpServletRequest request) {
        String message = e.getBindingResult().getFieldError() != null
                ? e.getBindingResult().getFieldError().getDefaultMessage()
                : ErrorCode.PARAMS_ERROR.getMessage();
        log.warn("参数绑定失败, uri={}, message={}", request.getRequestURI(), message);
        return Result.error(ErrorCode.PARAMS_ERROR, message);
    }

    /** 请求参数类型不匹配（如 lastId / size 传了非数字） */
    @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
    public Result<Boolean> handleTypeMismatchException(
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException e,
            HttpServletRequest request) {
        log.warn("请求参数类型错误, uri={}, name={}", request.getRequestURI(), e.getName());
        return Result.error(ErrorCode.PARAMS_ERROR, "请求参数类型错误: " + e.getName());
    }

    /** 请求体缺失或 JSON 格式错误 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<Boolean> handleNotReadableException(HttpMessageNotReadableException e, HttpServletRequest request) {
        log.warn("请求体解析失败, uri={}", request.getRequestURI());
        return Result.error(ErrorCode.PARAMS_ERROR, "请求体格式错误");
    }

    /** 头像超过大小限制（由 multipart 配置触发） */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Result<Boolean> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException e, HttpServletRequest request) {
        log.warn("上传文件超过大小限制, uri={}", request.getRequestURI());
        return Result.error(ErrorCode.PARAMS_ERROR, "头像不能超过 2MB");
    }

    /** multipart 缺少文件字段 */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public Result<Boolean> handleMissingPart(MissingServletRequestPartException e, HttpServletRequest request) {
        log.warn("缺少上传文件字段, uri={}, part={}", request.getRequestURI(), e.getRequestPartName());
        return Result.error(ErrorCode.PARAMS_ERROR, "请选择要上传的头像文件");
    }

    /** 唯一索引冲突（并发注册同账号兜底） */
    @ExceptionHandler(DuplicateKeyException.class)
    public Result<Boolean> handleDuplicateKey(DuplicateKeyException e, HttpServletRequest request) {
        log.warn("唯一键冲突, uri={}, message={}", request.getRequestURI(), e.getMessage());
        return Result.error(ErrorCode.ACCOUNT_EXIST);
    }

    /** 兜底：未知系统异常 */
    @ExceptionHandler(Exception.class)
    public Result<Boolean> handleException(Exception e, HttpServletRequest request) {
        log.error("系统异常, uri={}", request.getRequestURI(), e);
        return Result.error(ErrorCode.SYSTEM_ERROR, ErrorCode.SYSTEM_ERROR.getMessage());
    }
}
