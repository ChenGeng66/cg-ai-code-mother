package com.cg.cgaicodemother.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 用户修改自己的应用请求（目前仅支持修改应用名称）
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppUpdateDTO implements Serializable {

    /** 新应用名称（非空，≤256 字符） */
    @NotBlank(message = "应用名称不能为空")
    @Size(max = 256, message = "应用名称不能超过 256 字符")
    private String appName;
}
