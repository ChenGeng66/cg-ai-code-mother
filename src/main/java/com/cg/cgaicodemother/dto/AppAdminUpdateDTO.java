package com.cg.cgaicodemother.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 管理员更新任意应用请求（支持更新应用名称、应用封面、优先级）
 *
 * <p>字段为 null 表示不修改；三者可只传其一。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppAdminUpdateDTO implements Serializable {

    /** 应用名称（可选，≤256 字符） */
    @Size(max = 256, message = "应用名称不能超过 256 字符")
    private String appName;

    /** 应用封面 URL（可选，≤512 字符；传空串表示清空封面） */
    @Size(max = 512, message = "应用封面 URL 不能超过 512 字符")
    private String cover;

    /** 优先级（可选，>0 视为精选） */
    private Integer priority;
}
