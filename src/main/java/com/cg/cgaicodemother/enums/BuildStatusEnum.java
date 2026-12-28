package com.cg.cgaicodemother.enums;

import java.util.Arrays;

/**
 * 工程项目构建状态枚举（方案 18 第 2.1 节）。
 *
 * <p>状态机：NOT_BUILT → BUILDING → SUCCESS / FAILED；SUCCESS / FAILED 可手动重新构建回到 BUILDING；
 * 保存新代码（生成/修改成功）时重置为 NOT_BUILT 并清理旧产物，随后自动触发构建。
 */
public enum BuildStatusEnum {

    /** 尚未构建 / 新代码已保存待构建 / 构建产物已清空 */
    NOT_BUILT("NOT_BUILT", "未构建"),

    /** 构建任务进行中（禁止重复触发构建、禁止再次生成、禁止部署） */
    BUILDING("BUILDING", "构建中"),

    /** 当前代码构建成功，产物可用（可预览、可部署） */
    SUCCESS("SUCCESS", "构建成功"),

    /** 最近一次构建失败 */
    FAILED("FAILED", "构建失败");

    private final String code;

    private final String text;

    BuildStatusEnum(String code, String text) {
        this.code = code;
        this.text = text;
    }

    public String getCode() {
        return code;
    }

    public String getText() {
        return text;
    }

    /** 按编码查找，找不到返回 null */
    public static BuildStatusEnum of(String code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(s -> s.code.equals(code))
                .findFirst()
                .orElse(null);
    }

    /** 当前编码是否等于该状态（null 安全） */
    public boolean matches(String code) {
        return this.code.equals(code);
    }
}
