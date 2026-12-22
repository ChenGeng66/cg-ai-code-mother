package com.cg.cgaicodemother.enums;

import java.util.Arrays;

/**
 * 应用部署状态枚举（方案 10 第三章）。
 *
 * <p>状态机：NOT_DEPLOYED → DEPLOYING → DEPLOYED / FAILED；FAILED 可重试；
 * DEPLOYED 可重新部署（回到 DEPLOYING）；取消部署/删除/强制下线回到 NOT_DEPLOYED。
 * 数据库 app.deployStatus 与接口传输均使用 {@link #getCode()}。
 */
public enum DeployStatusEnum {

    /** 未部署（含从未部署、已下线、下线后重新编辑） */
    NOT_DEPLOYED("NOT_DEPLOYED", "未部署"),

    /** 部署中（异步复制中，禁止重复发起） */
    DEPLOYING("DEPLOYING", "部署中"),

    /** 已部署，链接可访问 */
    DEPLOYED("DEPLOYED", "已部署"),

    /** 部署失败，可重试 */
    FAILED("FAILED", "部署失败");

    /** 状态编码（落库、接口传输用） */
    private final String code;

    /** 状态中文说明 */
    private final String label;

    DeployStatusEnum(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    /** 按编码查找，找不到返回 null */
    public static DeployStatusEnum of(String code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(status -> status.code.equals(code))
                .findFirst()
                .orElse(null);
    }
}
