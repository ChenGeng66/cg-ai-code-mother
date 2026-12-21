package com.cg.cgaicodemother.ai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import dev.langchain4j.model.output.structured.Description;

/**
 * AI 生成的单个文件。
 *
 * <p>字段描述与 {@link GeneratedCodeSchema} 中的 JSON Schema 保持一致。
 *
 * @param path    文件相对名（index.html / style.css / script.js）
 * @param content 完整文件源码字符串
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@Description(GeneratedCodeSchema.DESC_FILE)
public record GeneratedFile(
        @Description(GeneratedCodeSchema.DESC_PATH)
        @JsonPropertyDescription(GeneratedCodeSchema.DESC_PATH)
        String path,

        @Description(GeneratedCodeSchema.DESC_CONTENT)
        @JsonPropertyDescription(GeneratedCodeSchema.DESC_CONTENT)
        String content
) {
}
