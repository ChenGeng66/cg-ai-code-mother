package com.cg.cgaicodemother.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 创建应用请求
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppGenerateDTO implements Serializable {

    /** 用户需求描述（1~2000 字符） */
    @NotBlank(message = "需求不能为空")
    @Size(max = 2000, message = "需求不能超过 2000 字符")
    private String requirement;

    /** 生成模式：single（单文件 HTML）/ multi（index.html + style.css + script.js），缺省 single */
    @Pattern(regexp = "single|multi", message = "mode 只能为 single 或 multi")
    private String mode;
}
