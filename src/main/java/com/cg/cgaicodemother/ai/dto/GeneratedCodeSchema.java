package com.cg.cgaicodemother.ai.dto;

import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.request.ResponseFormatType;
import dev.langchain4j.model.chat.request.json.JsonArraySchema;
import dev.langchain4j.model.chat.request.json.JsonEnumSchema;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonSchema;
import dev.langchain4j.model.chat.request.json.JsonStringSchema;

/**
 * 生成结果的 JSON Schema 定义（OpenAI 兼容的 {@code response_format={"type":"json_schema"}}）。
 *
 * <p>结构对应 {@link GeneratedCode} / {@link GeneratedFile}，这里手工内联展开（不使用 $defs/$ref），
 * 兼容性更好；所有对象均声明 {@code additionalProperties=false} 且全部字段 required，满足 strict 模式要求。
 *
 * <p>字段描述常量同时被结果类上的 {@code @Description} / {@code @JsonPropertyDescription} 引用，
 * 保证「Schema 描述」与「代码文档」一致。
 */
public final class GeneratedCodeSchema {

    /** response_format 中 json_schema 的名称 */
    public static final String NAME = "generated_code";

    public static final String DESC_RESULT =
            "AI 生成的应用代码结果：包含生成模式、文件列表和一句话摘要";

    public static final String DESC_MODE =
            "生成模式：只能为 single（单 HTML 文件）或 multi（index.html + style.css + script.js 三文件）";

    public static final String DESC_FILES =
            "生成的文件列表。single 模式必须且只能包含 1 个 index.html；multi 模式必须依次包含 index.html、style.css、script.js 三个文件";

    public static final String DESC_SUMMARY =
            "对生成应用的一句话中文说明，不超过 50 字，不包含换行";

    public static final String DESC_FILE =
            "单个生成文件，包含文件名与完整源码";

    public static final String DESC_PATH =
            "文件相对路径（只允许 index.html、style.css、script.js 之一）";

    public static final String DESC_CONTENT =
            "完整文件源码字符串；换行、双引号、反斜杠等必须按 JSON 字符串规则正确转义";

    private GeneratedCodeSchema() {
    }

    /**
     * 构建结构化输出使用的 ResponseFormat。
     *
     * <p>LangChain4j 中以 {@code type=JSON} + 非空 jsonSchema 表示 OpenAI 的 json_schema 模式，
     * 由 OpenAI 协议适配层转成 {@code {"type":"json_schema", ...}}。
     */
    public static ResponseFormat responseFormat() {
        JsonObjectSchema fileSchema = JsonObjectSchema.builder()
                .description(DESC_FILE)
                .addProperty("path", JsonEnumSchema.builder()
                        .description(DESC_PATH)
                        .enumValues("index.html", "style.css", "script.js")
                        .build())
                .addProperty("content", JsonStringSchema.builder()
                        .description(DESC_CONTENT)
                        .build())
                .required("path", "content")
                .additionalProperties(false)
                .build();

        JsonObjectSchema rootSchema = JsonObjectSchema.builder()
                .description(DESC_RESULT)
                .addProperty("mode", JsonEnumSchema.builder()
                        .description(DESC_MODE)
                        .enumValues("single", "multi")
                        .build())
                .addProperty("files", JsonArraySchema.builder()
                        .description(DESC_FILES)
                        .items(fileSchema)
                        .build())
                .addProperty("summary", JsonStringSchema.builder()
                        .description(DESC_SUMMARY)
                        .build())
                .required("mode", "files", "summary")
                .additionalProperties(false)
                .build();

        return ResponseFormat.builder()
                .type(ResponseFormatType.JSON)
                .jsonSchema(JsonSchema.builder()
                        .name(NAME)
                        .rootElement(rootSchema)
                        .build())
                .build();
    }
}
