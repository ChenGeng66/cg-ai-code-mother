package com.cg.cgaicodemother.controller;

import com.cg.cgaicodemother.common.Result;
import com.cg.cgaicodemother.context.UserContext;
import com.cg.cgaicodemother.dto.ChatToGenCodeDTO;
import com.cg.cgaicodemother.service.AppChatFacade;
import com.cg.cgaicodemother.vo.ChatMessageVO;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.concurrent.Executor;

/**
 * 应用对话接口（方案 08 第 5 章）：统一生成入口 + 对话历史。
 *
 * <p>路径前缀 /app/chat，与旧 AI 生成模块 /app、本期管理 /app/manage 区分。
 * 生成/历史全部走 JWT 拦截器 + app 归属校验。SSE 生成在 Controller 同步取 userId
 * 作为参数传入异步任务，避免 ThreadLocal 跨线程丢失（方案 08 第 5.3 节）。
 */
@RestController
@RequestMapping("/app/chat")
public class AppChatController {

    private final AppChatFacade appChatFacade;
    private final Executor aiGenerateExecutor;
    /** SSE 连接超时：单次生成超时 ×（1 首轮 + maxRetry 次重试）+ 缓冲 */
    private final long sseTimeoutMillis;

    public AppChatController(AppChatFacade appChatFacade,
                             @Qualifier("aiGenerateExecutor") Executor aiGenerateExecutor,
                             @Value("${ai.timeout-seconds:300}") long timeoutSeconds,
                             @Value("${ai.retry:2}") int maxRetry) {
        this.appChatFacade = appChatFacade;
        this.aiGenerateExecutor = aiGenerateExecutor;
        this.sseTimeoutMillis = (timeoutSeconds * (maxRetry + 1) + 30) * 1000L;
    }

    /** 统一对话生成（SSE 流式，首次/继续合一） */
    @PostMapping("/gen-code")
    public SseEmitter genCode(@Valid @RequestBody ChatToGenCodeDTO dto) {
        Long userId = UserContext.getUserId();
        SseEmitter emitter = new SseEmitter(sseTimeoutMillis);
        aiGenerateExecutor.execute(() -> appChatFacade.chatToGenCode(userId, dto, emitter));
        return emitter;
    }

    /** 对话历史（归属校验后按 id 正序） */
    @GetMapping("/{appId}/messages")
    public Result<List<ChatMessageVO>> messages(@PathVariable Long appId) {
        Long userId = UserContext.getUserId();
        return Result.success(appChatFacade.listMessages(userId, appId).stream()
                .map(ChatMessageVO::from)
                .toList());
    }
}
