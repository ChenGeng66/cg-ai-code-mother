package com.cg.cgaicodemother.exception;

import lombok.Getter;

/**
 * 自定义业务异常
 *
 * <p>用于承载业务错误码和错误信息，配合全局异常处理器返回统一格式。
 * 继承 RuntimeException，无需强制 try-catch，可在业务逻辑中直接抛出。
 */
@Getter
public class BusinessException extends RuntimeException {

    /** 错误码 */
    private final int code;

    /** 仅传错误码，错误信息取枚举中的默认值 */
    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.code = errorCode.getCode();
    }

    /** 传错误码 + 自定义错误信息（覆盖枚举默认值） */
    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.code = errorCode.getCode();
    }

    /** 直接传错误码 + 错误信息，不与枚举绑定（灵活兜底） */
    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
    }
}
