package com.cg.cgaicodemother.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.io.Serializable;

/**
 * 管理员应用查询条件（支持根据除时间外的任何字段精确查询）
 *
 * <p>字段为 null 表示不作为查询条件；多个字段同时传入时按 AND 组合。
 * 时间字段（createTime / updateTime / editTime / deployedTime）不在查询范围内。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppQueryDTO implements Serializable {

    /** 应用ID */
    private Long id;

    /** 应用名称 */
    private String appName;

    /** 应用封面 URL */
    private String cover;

    /** 应用初始化 prompt */
    private String initPrompt;

    /** 代码生成类型：single / multi */
    private String codeGenType;

    /** 部署标识 */
    private String deployKey;

    /** 部署状态：NOT_DEPLOYED / DEPLOYING / DEPLOYED / FAILED */
    private String deployStatus;

    /** 优先级 */
    private Integer priority;

    /** 创建用户 id */
    private Long userId;

    /** 是否删除：0-否 / 1-是 */
    private Integer isDelete;
}
