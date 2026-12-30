package com.cg.cgaicodemother.service.ai;

import com.cg.cgaicodemother.ai.AppGenerator;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.service.TokenStream;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 流式空闲超时：模型侧半途卡流（连接不断、无任何 token）时应在空闲超时后快速失败，
 * 而不是干等满 timeout-seconds。
 */
class AiGenerationServiceIdleTimeoutTest {

    @Test
    void stalledStreamFailsAfterIdleTimeout() {
        AiGenerationService service = new AiGenerationService(
                new StalledGenerator(), new CodeValidator(new ObjectMapper()), 0, 300, 1);

        long start = System.nanoTime();
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.generate("做一个倒计时", AppGenerationTypeEnum.SINGLE, new SseEmitter()));
        long elapsedMillis = (System.nanoTime() - start) / 1_000_000;

        assertTrue(ex.getMessage().contains("未收到新内容"), "失败原因应指明空闲超时：" + ex.getMessage());
        assertTrue(elapsedMillis < 5000, "应在空闲超时（1s）附近失败，实际耗时 " + elapsedMillis + "ms");
    }

    /** 永远不回调任何事件的 TokenStream：模拟连接没断但模型不再吐字的卡流场景 */
    private static final class StalledTokenStream implements TokenStream {
        @Override
        public TokenStream onPartialResponse(Consumer<String> handler) {
            return this;
        }

        @Override
        public TokenStream onRetrieved(Consumer<List<dev.langchain4j.rag.content.Content>> handler) {
            return this;
        }

        @Override
        public TokenStream onToolExecuted(Consumer<dev.langchain4j.service.tool.ToolExecution> handler) {
            return this;
        }

        @Override
        public TokenStream onCompleteResponse(Consumer<dev.langchain4j.model.chat.response.ChatResponse> handler) {
            return this;
        }

        @Override
        public TokenStream onError(Consumer<Throwable> handler) {
            return this;
        }

        @Override
        public TokenStream ignoreErrors() {
            return this;
        }

        @Override
        public void start() {
            // 不触发任何回调，模拟卡流
        }
    }

    private static final class StalledGenerator implements AppGenerator {
        private final TokenStream stream = new StalledTokenStream();

        @Override
        public TokenStream generateSingle(String requirement) {
            return stream;
        }

        @Override
        public TokenStream generateMulti(String requirement) {
            return stream;
        }

        @Override
        public TokenStream modifySingle(String currentCode, String memory, String selectionBlock, String requirement) {
            return stream;
        }

        @Override
        public TokenStream modifyMulti(String currentCode, String memory, String selectionBlock, String requirement) {
            return stream;
        }
    }
}
