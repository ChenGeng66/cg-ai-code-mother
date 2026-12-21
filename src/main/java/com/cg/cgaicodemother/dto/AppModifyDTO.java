package com.cg.cgaicodemother.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 继续修改应用请求
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppModifyDTO implements Serializable {

    /** 本次修改需求（1~2000 字符） */
    @NotBlank(message = "修改需求不能为空")
    @Size(max = 2000, message = "修改需求不能超过 2000 字符")
    private String requirement;

    /** 是否确认覆盖当前代码（覆盖式重生成，必须先确认） */
    private Boolean confirmOverwrite;
}
