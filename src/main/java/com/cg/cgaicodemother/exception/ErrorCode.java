package com.cg.cgaicodemother.exception;

import lombok.Getter;

/**
 * 自定义错误码
 *
 * <p>编码规则：前 3 位对齐主流 HTTP 状态码，后 2 位为业务细分序号，便于理解和排查。
 * 例如：未登录 = 40100（对齐 HTTP 401 Unauthorized），无权限 = 40300（对齐 HTTP 403 Forbidden）。
 */
@Getter
public enum ErrorCode {

    /* ========== 成功 ========== */
    SUCCESS(0, "ok"),

    /* ========== 4xx 客户端错误 ========== */
    /** 请求参数错误（对齐 HTTP 400） */
    PARAMS_ERROR(40000, "请求参数错误"),
    /** 未登录（对齐 HTTP 401） */
    NOT_LOGIN_ERROR(40100, "未登录"),
    /** 账号或密码错误（对齐 HTTP 401，业务细分） */
    LOGIN_ERROR(40101, "账号或密码错误"),
    /** 无权限（对齐 HTTP 403） */
    NO_AUTH_ERROR(40300, "无权限"),
    /** 请求资源不存在（对齐 HTTP 404） */
    NOT_FOUND_ERROR(40400, "请求数据不存在"),
    /** 请求方式不支持（对齐 HTTP 405） */
    METHOD_NOT_ALLOWED_ERROR(40500, "请求方式不支持"),
    /** 重复请求 / 资源冲突（对齐 HTTP 409） */
    CONFLICT_ERROR(40900, "请求冲突"),
    /** 账号已存在（对齐 HTTP 409，业务细分） */
    ACCOUNT_EXIST(40901, "账号已存在"),
    /** 部署进行中，重复发起被拒绝（对齐 HTTP 409，业务细分） */
    DEPLOY_IN_PROGRESS(40902, "部署正在进行中，请稍后再试"),
    /** 请求过于频繁 / 限流（对齐 HTTP 429） */
    TOO_MANY_REQUESTS_ERROR(42900, "请求过于频繁，请稍后再试"),
    /** AI 应用需求错误：需求为空/超长、修改未确认覆盖（对齐 HTTP 400，业务细分） */
    APP_REQUIREMENT_ERROR(40010, "需求内容为空或过长，或未确认覆盖"),
    /** 应用未生成代码，不能部署（对齐 HTTP 400，业务细分） */
    DEPLOY_NOT_READY(40011, "应用未生成代码，不能部署"),
    /** 工程项目未构建成功（或构建中），不能部署/预览（对齐 HTTP 400，业务细分） */
    BUILD_NOT_READY(40012, "项目未构建成功，不能部署"),
    /** 构建进行中，重复触发/生成被拒绝（对齐 HTTP 409，业务细分） */
    BUILD_IN_PROGRESS(40903, "项目正在构建中，请稍后再试"),

    /* ========== 5xx 服务端错误 ========== */
    /** 系统内部异常（对齐 HTTP 500） */
    SYSTEM_ERROR(50000, "系统内部异常"),
    /** 操作失败（对齐 HTTP 500，业务细分） */
    OPERATION_ERROR(50001, "操作失败"),
    /** AI 大模型调用失败（超时/网络/限流，对齐 HTTP 500，业务细分） */
    AI_CALL_ERROR(50010, "AI 调用失败，请稍后重试"),
    /** AI 生成结果格式不合法且重试耗尽（对齐 HTTP 500，业务细分） */
    AI_FORMAT_ERROR(50011, "生成结果格式不合法，请重试"),
    /** 代码落盘失败（对齐 HTTP 500，业务细分） */
    CODE_STORAGE_ERROR(50012, "代码保存失败"),
    /** 部署 / 下线失败（对齐 HTTP 500，业务细分） */
    DEPLOY_ERROR(50013, "部署失败，请稍后重试"),
    /** 构建服务异常（builder 不可达 / 线程池拒绝 / 提交失败，对齐 HTTP 500，业务细分） */
    BUILD_SERVICE_ERROR(50014, "构建服务异常，请稍后重试"),
    /** 工程项目生成失败（步数超限/超时/结构校验修复耗尽，对齐 HTTP 500，业务细分） */
    PROJECT_GENERATION_ERROR(50015, "工程项目生成失败"),
    /** 第三方服务调用失败（对齐 HTTP 502，业务细分） */
    THIRD_PARTY_ERROR(50200, "第三方服务调用失败"),
    /** 会话服务（Redis）不可用，fail-closed 不放行（对齐 HTTP 503，业务细分） */
    SESSION_UNAVAILABLE(50300, "会话服务不可用，请稍后重试");

    /** 错误码 */
    private final int code;

    /** 错误信息 */
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
