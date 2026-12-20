package com.cg.cgaicodemother.exception;

/**
 * 抛异常工具类
 *
 * <p>把「if (条件) throw 异常」压缩成一行，常用于参数校验，保持业务代码简洁。
 */
public class ThrowUtils {

    private ThrowUtils() {
    }

    /** 条件成立时，抛出指定的运行时异常 */
    public static void throwIf(boolean condition, RuntimeException e) {
        if (condition) {
            throw e;
        }
    }

    /** 条件成立时，按错误码抛出业务异常（使用枚举默认信息） */
    public static void throwIf(boolean condition, ErrorCode errorCode) {
        throwIf(condition, new BusinessException(errorCode));
    }

    /** 条件成立时，按错误码抛出业务异常（使用自定义信息） */
    public static void throwIf(boolean condition, ErrorCode errorCode, String message) {
        throwIf(condition, new BusinessException(errorCode, message));
    }
}
