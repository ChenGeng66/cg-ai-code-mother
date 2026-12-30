package com.cg.cgaicodemother.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 统一对话生成请求（方案 08 第 5.1 节）。
 *
 * <p>前端只传 appId + message，不传 mode、不判断首次/继续：mode 从 app.codeGenType 读，
 * 首次/继续由后端判断。message 允许为空——首次生成时后端会用 app.initPrompt 兜底
 * （故此处不加 @NotBlank，长度与空值校验放在 Facade 按场景处理，复用错误码 40010）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ChatToGenCodeDTO implements Serializable {

    /** 应用 id（必填且 > 0） */
    @NotNull(message = "应用 id 不能为空")
    private Long appId;

    /** 本轮用户消息（1~2000 字符；首次可为空，回退 initPrompt） */
    @Size(max = 2000, message = "消息不能超过 2000 字符")
    private String message;

    /** 可视化修改：用户选中的页面元素摘要（可选；不传 / null = 普通文字修改） */
    @Valid
    private VisualSelectionDTO visualSelection;
}
