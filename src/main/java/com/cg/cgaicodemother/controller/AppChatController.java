package com.cg.cgaicodemother.controller;

import com.cg.cgaicodemother.common.Result;
import com.cg.cgaicodemother.context.UserContext;
import com.cg.cgaicodemother.dto.ChatToGenCodeDTO;
import com.cg.cgaicodemother.service.AppChatFacade;
import com.cg.cgaicodemother.vo.ChatHistoryVO;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.concurrent.Executor;

/**
 * 应用对话接口（对话历史模块方案 15 第三、四章）：统一生成入口 + 游标分页历史。
 *
 * <p>路径前缀 /app/chat，与旧 AI 生成模块 /app、本期管理 /app/manage 区分。
 * 生成只允许创建者本人，历史读取允许创建者或管理员（只读）。SSE 生成在 Controller
 * 同步取 userId 作为参数传入异步任务，避免 ThreadLocal 跨线程丢失。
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

    /**
     * 对话历史（游标分页，时间正序）
     *
     * @param lastId 游标：已加载最早一条消息 id；不传 = 最新一页
     * @param size   每页条数，默认 10，范围 1~50
     */
    @GetMapping("/{appId}/messages")
    public Result<ChatHistoryVO> messages(@PathVariable Long appId,
                                          @RequestParam(required = false) Long lastId,
                                          @RequestParam(required = false, defaultValue = "10") Integer size) {
        return Result.success(appChatFacade.listMessages(
                UserContext.getUserId(), UserContext.getUserRole(), appId, lastId, size));
    }
}
