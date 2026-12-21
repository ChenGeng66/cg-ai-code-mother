package com.cg.cgaicodemother.service.ai;

import com.cg.cgaicodemother.ai.dto.GeneratedCode;
import com.cg.cgaicodemother.ai.dto.GeneratedFile;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.model.output.FinishReason;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * AI 生成结果校验器（方案 05 第 6.3 节）。
 *
 * <p>四层保障的第三、四层：JSON 反序列化 + 业务校验。
 * 任何校验失败都返回失败结果，由上层决定重试（≤2 次）。
 */
@Component
public class CodeValidator {

    private static final int MAX_FILE_BYTES = 200 * 1024;
    private static final String[] FRAMEWORK_MARKERS = {
            "cdn.jsdelivr.net/npm/vue", "unpkg.com/vue", "cdn.vuejs.org",
            "unpkg.com/react", "cdn.jsdelivr.net/npm/react", "cdn.reactjs.org",
            "cdn.jsdelivr.net/npm/angular", "unpkg.com/@angular",
            "code.jquery.com", "cdn.jsdelivr.net/npm/jquery"
    };

    private final ObjectMapper objectMapper;

    public CodeValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** 校验结果 */
    public record ValidationResult(boolean ok, GeneratedCode code, String reason) {
        static ValidationResult fail(String reason) {
            return new ValidationResult(false, null, reason);
        }

        static ValidationResult success(GeneratedCode code) {
            return new ValidationResult(true, code, null);
        }
    }

    /**
     * 校验完整生成文本。
     *
     * @param fullText     AI 输出的完整 JSON 文本
     * @param finishReason 结束原因（LENGTH 表示被截断）
     * @param expectedType 用户请求的生成类型，模型输出的 mode 必须与之一致
     */
    public ValidationResult validate(String fullText, FinishReason finishReason, AppGenerationTypeEnum expectedType) {
        // 规则1：被截断（max_tokens 不足）
        if (finishReason == FinishReason.LENGTH) {
            return ValidationResult.fail("输出被截断（达到 max_tokens）");
        }

        // 规则2：非空（DeepSeek JSON Mode 非法输出会返回空/纯空格 content）
        if (fullText == null || fullText.isBlank()) {
            return ValidationResult.fail("AI 返回空内容");
        }

        // 规则3：JSON 合法且能反序列化
        GeneratedCode code;
        try {
            code = objectMapper.readValue(fullText, GeneratedCode.class);
        } catch (Exception e) {
            return ValidationResult.fail("JSON 解析失败: " + e.getMessage());
        }
        if (code == null) {
            return ValidationResult.fail("JSON 解析结果为空");
        }

        // 规则4：mode 合法且与请求模式一致
        String mode = code.mode();
        AppGenerationTypeEnum actualType = AppGenerationTypeEnum.of(mode);
        if (actualType == null) {
            return ValidationResult.fail("mode 非法: " + mode);
        }
        if (expectedType != null && actualType != expectedType) {
            return ValidationResult.fail("mode 与请求不一致：期望 " + expectedType.getCode() + "，实际 " + mode);
        }

        // 规则5：文件列表非空
        List<GeneratedFile> files = code.files();
        if (files == null || files.isEmpty()) {
            return ValidationResult.fail("files 为空");
        }

        // 规则6：文件数量/命名 + 路径白名单 + 内容非空
        List<String> requiredPaths = actualType.getFilePaths();
        if (files.size() != requiredPaths.size()) {
            return ValidationResult.fail(actualType.getCode() + " 模式应包含 " + requiredPaths.size() + " 个文件");
        }
        Set<String> allowedPaths = actualType.getFilePathSet();
        Set<String> seen = new HashSet<>();
        for (GeneratedFile file : files) {
            String path = file.path();
            String content = file.content();
            if (path == null || !allowedPaths.contains(path)) {
                return ValidationResult.fail("非法文件路径: " + path);
            }
            if (!seen.add(path)) {
                return ValidationResult.fail("重复文件: " + path);
            }
            if (content == null || content.isBlank()) {
                return ValidationResult.fail("文件内容为空: " + path);
            }
            if (content.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_FILE_BYTES) {
                return ValidationResult.fail("文件超过 200KB: " + path);
            }
            // 禁止框架
            String lower = content.toLowerCase();
            for (String marker : FRAMEWORK_MARKERS) {
                if (lower.contains(marker)) {
                    return ValidationResult.fail("禁止引入前端框架: " + marker);
                }
            }
        }
        // 必须包含该模式要求的全部文件
        if (!seen.containsAll(requiredPaths)) {
            return ValidationResult.fail(actualType.getCode() + " 模式缺少必需文件");
        }

        // 规则7：HTML 结构
        String html = files.stream()
                .filter(f -> "index.html".equals(f.path()))
                .map(GeneratedFile::content)
                .findFirst().orElse("");
        String htmlLower = html.toLowerCase();
        if (!htmlLower.contains("<!doctype") && !htmlLower.contains("<html")) {
            return ValidationResult.fail("index.html 缺少 HTML 结构");
        }
        // multi 模式下 index.html 必须引用 style.css 与 script.js（模板约束）
        if (actualType.isMulti()) {
            if (!htmlLower.contains("style.css") || !htmlLower.contains("script.js")) {
                return ValidationResult.fail("multi 模式 index.html 须引用 style.css 与 script.js");
            }
        }

        return ValidationResult.success(code);
    }
}
