package com.cg.cgaicodemother.common;

import com.cg.cgaicodemother.exception.ErrorCode;
import lombok.Data;

import java.io.Serializable;

/**
 * 统一返回结果
 *
 * <p>所有接口统一返回该结构，前端只需按 code / data / message 解析。
 *
 * @param <T> 业务数据类型
 */
@Data
public class Result<T> implements Serializable {

    /** 错误码，0 表示成功 */
    private int code;

    /** 返回数据 */
    private T data;

    /** 返回信息 */
    private String message;

    /** 成功，无数据 */
    public static <T> Result<T> success() {
        return success(null);
    }

    /** 成功，带数据 */
    public static <T> Result<T> success(T data) {
        Result<T> result = new Result<>();
        result.setCode(ErrorCode.SUCCESS.getCode());
        result.setData(data);
        result.setMessage(ErrorCode.SUCCESS.getMessage());
        return result;
    }

    /** 成功，带数据和自定义信息 */
    public static <T> Result<T> success(T data, String message) {
        Result<T> result = success(data);
        result.setMessage(message);
        return result;
    }

    /** 失败，按错误码（使用枚举默认信息） */
    public static <T> Result<T> error(ErrorCode errorCode) {
        return error(errorCode, errorCode.getMessage());
    }

    /** 失败，按错误码 + 自定义信息 */
    public static <T> Result<T> error(ErrorCode errorCode, String message) {
        Result<T> result = new Result<>();
        result.setCode(errorCode.getCode());
        result.setMessage(message);
        return result;
    }

    /** 失败，直接传数字错误码 + 信息（灵活兜底） */
    public static <T> Result<T> error(int code, String message) {
        Result<T> result = new Result<>();
        result.setCode(code);
        result.setMessage(message);
        return result;
    }
}
