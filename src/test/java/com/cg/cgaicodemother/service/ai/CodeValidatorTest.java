package com.cg.cgaicodemother.service.ai;

import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.model.output.FinishReason;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** CodeValidator 单元测试：校验规则基于生成类型枚举 */
class CodeValidatorTest {

    private final CodeValidator validator = new CodeValidator(new ObjectMapper());

    private static final String SINGLE_OK = """
            {"mode":"single","files":[{"path":"index.html","content":"<!DOCTYPE html><html><body>hi</body></html>"}],"summary":"ok"}
            """;

    private static final String MULTI_OK = """
            {"mode":"multi","files":[
              {"path":"index.html","content":"<!DOCTYPE html><html><head><link rel=\\"stylesheet\\" href=\\"style.css\\"></head><body><script src=\\"script.js\\"></script></body></html>"},
              {"path":"style.css","content":"body{margin:0}"},
              {"path":"script.js","content":"console.log(1)"}
            ],"summary":"ok"}
            """;

    @Test
    void singleValid() {
        var result = validator.validate(SINGLE_OK, FinishReason.STOP, AppGenerationTypeEnum.SINGLE);
        assertTrue(result.ok(), result.reason());
    }

    @Test
    void multiValid() {
        var result = validator.validate(MULTI_OK, FinishReason.STOP, AppGenerationTypeEnum.MULTI);
        assertTrue(result.ok(), result.reason());
    }

    @Test
    void modeMismatchFails() {
        var result = validator.validate(SINGLE_OK, FinishReason.STOP, AppGenerationTypeEnum.MULTI);
        assertFalse(result.ok());
        assertTrue(result.reason().contains("不一致"));
    }

    @Test
    void truncatedFails() {
        var result = validator.validate(SINGLE_OK, FinishReason.LENGTH, AppGenerationTypeEnum.SINGLE);
        assertFalse(result.ok());
    }

    @Test
    void illegalModeFails() {
        String text = SINGLE_OK.replace("\"single\"", "\"foo\"");
        var result = validator.validate(text, FinishReason.STOP, AppGenerationTypeEnum.SINGLE);
        assertFalse(result.ok());
    }

    @Test
    void multiMissingFileFails() {
        String text = """
                {"mode":"multi","files":[
                  {"path":"index.html","content":"<!DOCTYPE html><html><head><link rel=\\"stylesheet\\" href=\\"style.css\\"></head><body><script src=\\"script.js\\"></script></body></html>"},
                  {"path":"style.css","content":"body{margin:0}"}
                ],"summary":"ok"}
                """;
        var result = validator.validate(text, FinishReason.STOP, AppGenerationTypeEnum.MULTI);
        assertFalse(result.ok());
    }
}
