package com.cg.cgaicodemother.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 创建应用请求
 *
 * <p>initPrompt 必填；appName / codeGenType 可选，服务端补默认值。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppCreateDTO implements Serializable {

    /** 应用初始化 prompt（必填） */
    @NotBlank(message = "初始化 prompt 不能为空")
    @Size(max = 8192, message = "初始化 prompt 不能超过 8192 字符")
    private String initPrompt;

    /** 应用名称（可选，缺省「未命名应用」） */
    @Size(max = 256, message = "应用名称不能超过 256 字符")
    private String appName;

    /** 代码生成类型（可选，缺省 single；仅允许 single / multi / vue） */
    private String codeGenType;
}
