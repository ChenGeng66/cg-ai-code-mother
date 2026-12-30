package com.cg.cgaicodemother.service.ai;

import com.cg.cgaicodemother.ai.AppGenerator;
import com.cg.cgaicodemother.ai.dto.GeneratedCode;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.service.ChatMemoryService;
import dev.langchain4j.model.output.FinishReason;
import dev.langchain4j.service.TokenStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * AI 生成编排服务（方案 05 第四、六章）：流式生成 + 逐字推送 + 校验 + 失败重试。
 *
 * <p>核心链路：
 * <pre>
 *   for attempt in 0..2:
 *       TokenStream 流式生成（JSON Mode）
 *       每个 token → StreamCodeExtractor 提取真实代码 → SSE code 事件逐字推送
 *       完整文本 → CodeValidator 校验
 *       成功 → 返回；失败 → SSE status(RETRY) 通知前端清空 → 重试
 *   重试耗尽 → 抛 50011
 * </pre>
 */
@Service
public class AiGenerationService {

    private final AppGenerator appGenerator;
    private final CodeValidator codeValidator;
    private final int maxRetry;
    private final long timeoutSeconds;
    /** 流式空闲超时：连续多久没收到任何 token 就判定流已卡死并提前失败（0 表示不启用） */
    private final long streamIdleTimeoutSeconds;

    /**
     * 代码增量合并推送：累计字符数达到该值即推送一次。
     * 状态机逐字符产出增量，若逐字符发 SSE，一个上万字符的页面会产生上万个事件，
     * 会把浏览器主线程压死（页面无响应），这里按字符数 + 时间间隔合批，保留逐字效果。
     */
    private static final int CODE_FLUSH_CHARS = 32;
    /** 代码增量合并推送：距上次推送超过该毫秒数即推送一次 */
    private static final long CODE_FLUSH_INTERVAL_MILLIS = 30;

    public AiGenerationService(AppGenerator appGenerator,
                               CodeValidator codeValidator,
                               @Value("${ai.retry:2}") int maxRetry,
                               @Value("${ai.timeout-seconds:300}") long timeoutSeconds,
                               @Value("${ai.stream-idle-timeout-seconds:60}") long streamIdleTimeoutSeconds) {
        this.appGenerator = appGenerator;
        this.codeValidator = codeValidator;
        this.maxRetry = maxRetry;
        this.timeoutSeconds = timeoutSeconds;
        this.streamIdleTimeoutSeconds = streamIdleTimeoutSeconds;
    }

    /**
     * 创建应用：按模式选对应提示词流式生成并校验。
     *
     * @param requirement 用户需求
     * @param type        生成类型枚举（决定提示词与文件约束）
     * @param emitter     SSE 通道
     * @return 校验通过的生成结果
     */
    public GeneratedCode generate(String requirement, AppGenerationTypeEnum type, SseEmitter emitter) {
        return runWithRetry(
                hint -> {
                    String prompt = hint == null ? requirement : withRetryHint(requirement, hint);
                    return type.isMulti()
                            ? appGenerator.generateMulti(prompt)
                            : appGenerator.generateSingle(prompt);
                },
                type,
                emitter
        );
    }

    /**
     * 修改应用（无历史记忆场景，旧 ai_app 链路保留使用）：等价于带占位记忆调用。
     */
    public GeneratedCode modify(String currentCode, String requirement, AppGenerationTypeEnum type, SseEmitter emitter) {
        return modify(currentCode, requirement, ChatMemoryService.NO_MEMORY_PLACEHOLDER, type, emitter);
    }

    /**
     * 修改应用：基于当前代码 + 历史对话记忆 + 修改需求，沿用应用原模式流式重生成。
     *
     * @param currentCode 当前代码 JSON
     * @param requirement 修改需求
     * @param memory      历史对话记忆（内部重试时保持不变，仅回灌失败原因）
     * @param type        应用当前生成类型（决定提示词与文件约束）
     * @param emitter     SSE 通道
     * @return 校验通过的生成结果
     */
    public GeneratedCode modify(String currentCode, String requirement, String memory,
                                AppGenerationTypeEnum type, SseEmitter emitter) {
        return modify(currentCode, requirement, memory, type, "", emitter);
    }

    /**
     * 修改应用（带选中元素上下文，可视化修改）：选中块为空 / null 时等同于不带选中的修改。
     *
     * @param selectionBlock 由 VisualSelectionPromptBuilder 生成的受控上下文块（普通修改为空串）
     */
    public GeneratedCode modify(String currentCode, String requirement, String memory,
                                AppGenerationTypeEnum type, String selectionBlock, SseEmitter emitter) {
        String safeMemory = (memory == null || memory.isBlank())
                ? ChatMemoryService.NO_MEMORY_PLACEHOLDER : memory;
        String safeSelectionBlock = selectionBlock == null ? "" : selectionBlock;
        return runWithRetry(
                hint -> {
                    String prompt = hint == null ? requirement : withRetryHint(requirement, hint);
                    return type.isMulti()
                            ? appGenerator.modifyMulti(currentCode, safeMemory, safeSelectionBlock, prompt)
                            : appGenerator.modifySingle(currentCode, safeMemory, safeSelectionBlock, prompt);
                },
                type,
                emitter
        );
    }

    /** 带重试的生成主循环 */
    private GeneratedCode runWithRetry(java.util.function.Function<String, TokenStream> streamSupplier,
                                       AppGenerationTypeEnum type, SseEmitter emitter) {
        String lastReason = "上一轮输出格式不合法";
        for (int attempt = 0; attempt <= maxRetry; attempt++) {
            if (attempt > 0) {
                SseHelper.sendStatus(emitter, "RETRY", "生成结果校验未通过，正在重新生成（第 " + attempt + " 次重试）");
            }
            StreamResult result = streamOnce(streamSupplier.apply(attempt == 0 ? null : lastReason), emitter);
            if (result.error != null) {
                lastReason = "AI 调用失败: " + result.error.getMessage();
                continue;
            }
            CodeValidator.ValidationResult validation = codeValidator.validate(result.fullText, result.finishReason, type);
            if (validation.ok()) {
                return validation.code();
            }
            lastReason = validation.reason();
        }
        throw new BusinessException(ErrorCode.AI_FORMAT_ERROR, "生成结果格式不合法（" + lastReason + "）");
    }

    /** 单次流式调用：收集完整文本 + 批量推送代码增量 */
    private StreamResult streamOnce(TokenStream stream, SseEmitter emitter) {
        StringBuilder fullText = new StringBuilder();
        StreamCodeExtractor extractor = new StreamCodeExtractor();
        Map<String, StringBuilder> pending = new LinkedHashMap<>();
        long[] lastFlushAt = {System.nanoTime()};
        // 最近一次收到模型回调（token / 完成 / 出错）的时间，用于识别「流卡死但连接没断」
        long[] lastActivityAt = {System.nanoTime()};
        CompletableFuture<FinishReason> finished = new CompletableFuture<>();

        stream
                .onPartialResponse(token -> {
                    if (finished.isDone()) {
                        return;
                    }
                    lastActivityAt[0] = System.nanoTime();
                    try {
                        fullText.append(token);
                        synchronized (pending) {
                            for (StreamCodeExtractor.CodeDelta delta : extractor.feed(token)) {
                                if (delta.path() == null) {
                                    continue;
                                }
                                pending.computeIfAbsent(delta.path(), k -> new StringBuilder())
                                        .append(delta.text());
                            }
                            long now = System.nanoTime();
                            boolean intervalReached = TimeUnit.NANOSECONDS.toMillis(now - lastFlushAt[0])
                                    >= CODE_FLUSH_INTERVAL_MILLIS;
                            if (intervalReached || pendingCharCount(pending) >= CODE_FLUSH_CHARS) {
                                flushCode(emitter, pending);
                                lastFlushAt[0] = now;
                            }
                        }
                    } catch (Exception e) {
                        // 推送失败（如浏览器关闭/刷新）：立即结束等待，避免占着限流空等超时
                        finished.completeExceptionally(e);
                    }
                })
                .onCompleteResponse(response -> {
                    if (finished.isDone()) {
                        return;
                    }
                    lastActivityAt[0] = System.nanoTime();
                    try {
                        synchronized (pending) {
                            flushCode(emitter, pending);
                        }
                    } catch (Exception e) {
                        finished.completeExceptionally(e);
                        return;
                    }
                    // 以完整响应文本为准（onPartialResponse 拼接可能因缓冲差异略有出入）
                    String text = response.aiMessage().text();
                    if (text != null && !text.isEmpty()) {
                        fullText.setLength(0);
                        fullText.append(text);
                    }
                    finished.complete(response.finishReason());
                })
                .onError(error -> {
                    lastActivityAt[0] = System.nanoTime();
                    finished.completeExceptionally(error);
                });
        stream.start();

        long deadlineAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
        long idleNanos = streamIdleTimeoutSeconds > 0
                ? TimeUnit.SECONDS.toNanos(streamIdleTimeoutSeconds) : Long.MAX_VALUE;
        // 分段等待：总超时兜底，同时每段检查「空闲时长」，把卡死的流尽早识别出来
        long pollNanos = TimeUnit.SECONDS.toNanos(1);
        while (true) {
            long remaining = deadlineAt - System.nanoTime();
            long waitNanos = Math.min(pollNanos, Math.max(0, remaining));
            try {
                FinishReason finishReason = finished.get(waitNanos, TimeUnit.NANOSECONDS);
                return new StreamResult(fullText.toString(), finishReason, null);
            } catch (TimeoutException e) {
                long now = System.nanoTime();
                if (now - lastActivityAt[0] >= idleNanos) {
                    return abandon(finished, new IllegalStateException(
                            "AI 流式输出中断：连续 " + streamIdleTimeoutSeconds + " 秒未收到新内容"));
                }
                if (now >= deadlineAt) {
                    return abandon(finished, new IllegalStateException("AI 生成超时"));
                }
            } catch (ExecutionException e) {
                return abandon(finished, e.getCause() != null ? e.getCause() : e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return abandon(finished, e);
            }
        }
    }

    /**
     * 放弃当前流：把 future 置为已完成，后续迟到的 token 回调会因 {@code finished.isDone()} 直接忽略，
     * 避免已失败/已重试的旧流继续往 SSE 推脏数据。
     */
    private StreamResult abandon(CompletableFuture<FinishReason> finished, Throwable error) {
        finished.completeExceptionally(error);
        return new StreamResult(null, null, error);
    }

    private int pendingCharCount(Map<String, StringBuilder> pending) {
        int total = 0;
        for (StringBuilder sb : pending.values()) {
            total += sb.length();
        }
        return total;
    }

    /** 把缓冲区里各文件的新增代码合并成一条 SSE code 事件推送 */
    private void flushCode(SseEmitter emitter, Map<String, StringBuilder> pending) {
        if (pending.isEmpty()) {
            return;
        }
        for (Map.Entry<String, StringBuilder> entry : pending.entrySet()) {
            if (entry.getValue().length() > 0) {
                SseHelper.sendCode(emitter, entry.getKey(), entry.getValue().toString());
            }
        }
        pending.clear();
    }

    /** 把失败原因回灌到提示词，提升重试成功率 */
    private String withRetryHint(String requirement, String reason) {
        return requirement + "\n\n（重要提示：请严格只输出符合约定结构的 JSON，不要输出任何解释文字或 Markdown 代码块。原因：" + reason + "）";
    }

    private record StreamResult(String fullText, FinishReason finishReason, Throwable error) {
    }
}
