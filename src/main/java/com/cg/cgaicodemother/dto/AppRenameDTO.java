package com.cg.cgaicodemother.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 重命名应用请求
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppRenameDTO implements Serializable {

    /** 新应用名称（非空，≤128 字符） */
    @NotBlank(message = "应用名称不能为空")
    @Size(max = 128, message = "应用名称不能超过 128 字符")
    private String appName;
}
