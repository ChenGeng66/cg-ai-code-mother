package com.cg.cgaicodemother.ai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import dev.langchain4j.model.output.structured.Description;

import java.util.List;

/**
 * AI 生成结果的结构化表示（对应方案 05 第六章 6.2）。
 *
 * <p>字段顺序与提示词约定一致：mode → files → summary，files 内 path 在前、content 在后。
 * 每个字段都带详细描述（LangChain4j {@link Description} + Jackson {@link JsonPropertyDescription}），
 * 与 {@link GeneratedCodeSchema} 中下发给模型的 JSON Schema 描述保持一致。
 *
 * @param mode    生成模式：single / multi
 * @param files   生成的文件列表
 * @param summary 一句话说明
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@Description(GeneratedCodeSchema.DESC_RESULT)
public record GeneratedCode(
        @Description(GeneratedCodeSchema.DESC_MODE)
        @JsonPropertyDescription(GeneratedCodeSchema.DESC_MODE)
        String mode,

        @Description(GeneratedCodeSchema.DESC_FILES)
        @JsonPropertyDescription(GeneratedCodeSchema.DESC_FILES)
        List<GeneratedFile> files,

        @Description(GeneratedCodeSchema.DESC_SUMMARY)
        @JsonPropertyDescription(GeneratedCodeSchema.DESC_SUMMARY)
        String summary
) {
}
