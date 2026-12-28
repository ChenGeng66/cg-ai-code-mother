package com.cg.cgaicodemother.service;

import cn.hutool.core.util.StrUtil;
import com.cg.cgaicodemother.ai.dto.GeneratedCode;
import com.cg.cgaicodemother.dto.ChatToGenCodeDTO;
import com.cg.cgaicodemother.entity.App;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.exception.ThrowUtils;
import com.cg.cgaicodemother.mapper.AppMapper;
import com.cg.cgaicodemother.service.ai.AiGenerationService;
import com.cg.cgaicodemother.service.ai.AppCodeStorage;
import com.cg.cgaicodemother.service.ai.GenerateRateLimiter;
import com.cg.cgaicodemother.service.ai.SseHelper;
import com.cg.cgaicodemother.vo.ChatHistoryVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 应用对话生成门面（方案 15 第四、五章）：统一「对话生成 + 两阶段落库 + 记忆装配 + 保存」编排。
 *
 * <p>两阶段占位落库：通过前置校验进入生成后，同事务写 user + assistant(GENERATING)；
 * 生成成功 / 失败都条件更新 assistant 占位并携带真实消息 id 推送 SSE；前置校验失败不落库。
 * 所有推送通过 safeXxx 捕获异常只记日志，保证「推送失败 / 浏览器断开」不影响消息状态收口与限流释放。
 */
@Slf4j
@Service
public class AppChatFacade {

    private static final String ADMIN_ROLE = "admin";
    private static final String GENERIC_FAIL_MESSAGE = "生成失败，请稍后重试";

    private final AppMapper appMapper;
    private final AiGenerationService aiGenerationService;
    private final AppCodeStorage appCodeStorage;
    private final GenerateRateLimiter rateLimiter;
    private final ChatMessageService chatMessageService;
    private final ChatMemoryService chatMemoryService;

    public AppChatFacade(AppMapper appMapper,
                         AiGenerationService aiGenerationService,
                         AppCodeStorage appCodeStorage,
                         GenerateRateLimiter rateLimiter,
                         ChatMessageService chatMessageService,
                         ChatMemoryService chatMemoryService) {
        this.appMapper = appMapper;
        this.aiGenerationService = aiGenerationService;
        this.appCodeStorage = appCodeStorage;
        this.rateLimiter = rateLimiter;
        this.chatMessageService = chatMessageService;
        this.chatMemoryService = chatMemoryService;
    }

    /**
     * 统一对话生成入口（SSE 流式）。
     *
     * @param userId  当前登录用户（Controller 同步取出传入，避免 ThreadLocal 跨线程丢失）
     * @param dto     请求（appId + message）
     * @param emitter SSE 通道
     */
    public void chatToGenCode(Long userId, ChatToGenCodeDTO dto, SseEmitter emitter) {
        boolean acquired = false;
        ChatMessageService.TurnMessages turn = null;
        try {
            App app = getOwnedApp(userId, dto.getAppId());
            AppGenerationTypeEnum type = AppGenerationTypeEnum.fromCode(app.getCodeGenType());

            // 限流失败不落库（42900）；Redis 异常由 tryAcquire 抛 50300，同样不落库
            if (!rateLimiter.tryAcquire(userId)) {
                safeSendError(emitter, ErrorCode.TOO_MANY_REQUESTS_ERROR.getCode(), "已有生成任务在进行中", null, null);
                return;
            }
            acquired = true;

            boolean first = isFirstGeneration(app);
            String requirement = resolveRequirement(first, dto, app);
            // 记忆装配在 startTurn 之前：当前轮尚未成功，不会进入记忆
            String memory = first ? null
                    : StrUtil.blankToDefault(chatMemoryService.buildMemory(app.getId()),
                    ChatMemoryService.NO_MEMORY_PLACEHOLDER);

            // 进入生成：受理即落库（user + assistant GENERATING 占位）
            turn = chatMessageService.startTurn(app.getId(), requirement);
            SseHelper.sendStatus(emitter, "GENERATING",
                    first ? "AI 正在生成代码..." : "AI 正在优化代码...");

            GeneratedCode code;
            if (first) {
                code = aiGenerationService.generate(requirement, type, emitter);
            } else {
                String currentCode = appCodeStorage.readCodeJson(type.getCode(), app.getId());
                code = aiGenerationService.modify(currentCode, requirement, memory, type, emitter);
            }

            SseHelper.sendStatus(emitter, "SAVING", "正在保存代码...");
            if (first) {
                appCodeStorage.save(type.getCode(), app.getId(), code);
                app.setGenerated(1);
            } else {
                appCodeStorage.overwrite(type.getCode(), app.getId(), code);
            }
            app.setEditTime(LocalDateTime.now());
            appMapper.updateById(app);

            // 先落库收口，再推送 SSE result（推送异常不影响消息状态）
            chatMessageService.finishTurnSuccess(turn.assistantMessageId(), code.summary());
            String summary = code.summary() == null ? "" : code.summary();
            safeSendResult(emitter, Map.of(
                    "appId", app.getId(),
                    "mode", type.getCode(),
                    "summary", summary,
                    "userMessageId", turn.userMessageId(),
                    "assistantMessageId", turn.assistantMessageId()
            ));
        } catch (BusinessException e) {
            // 已受理的失败：收口为 FAILED 并带消息 id 推 SSE；前置失败 turn 为 null，不落库
            markFailedQuietly(turn, e.getMessage());
            safeSendError(emitter, e.getCode(), e.getMessage(), userMessageId(turn), assistantMessageId(turn));
        } catch (Exception e) {
            log.error("生成失败 appId={}", dto.getAppId(), e);
            // 未知异常不把内部文案落库 / 返回给前端，详细堆栈只进日志
            markFailedQuietly(turn, GENERIC_FAIL_MESSAGE);
            safeSendError(emitter, ErrorCode.AI_CALL_ERROR.getCode(), GENERIC_FAIL_MESSAGE,
                    userMessageId(turn), assistantMessageId(turn));
        } finally {
            if (acquired) {
                try {
                    rateLimiter.release(userId);
                } catch (Exception e) {
                    log.warn("释放生成限流失败 userId={}: {}", userId, e.getMessage());
                }
            }
            safeComplete(emitter);
        }
    }

    /**
     * 对话历史游标分页（创建者或管理员可读，管理员只读）。
     *
     * @param userId   当前用户 id
     * @param userRole 当前用户角色（来自数据库）
     * @param appId    应用 id
     * @param lastId   游标（已加载最早一条消息 id）；不传 = 最新一页
     * @param size     每页条数，默认 10，范围 1~50
     */
    public ChatHistoryVO listMessages(Long userId, String userRole, Long appId, Long lastId, Integer size) {
        App app = getReadableApp(userId, userRole, appId);
        return chatMessageService.listPage(app.getId(), lastId, size);
    }

    /** 解析本轮需求：首次 message 优先、空回退 initPrompt；继续则 message 必填；为空 → 40010 */
    private String resolveRequirement(boolean first, ChatToGenCodeDTO dto, App app) {
        String requirement = first
                ? (StrUtil.isBlank(dto.getMessage()) ? app.getInitPrompt() : dto.getMessage())
                : dto.getMessage();
        ThrowUtils.throwIf(StrUtil.isBlank(requirement), ErrorCode.APP_REQUIREMENT_ERROR, "需求不能为空");
        return requirement;
    }

    /** 首次判断：generated==0 或目录无 index.html（兜底） */
    private boolean isFirstGeneration(App app) {
        Integer generated = app.getGenerated();
        if (generated == null || generated == 0) {
            return true;
        }
        return !appCodeStorage.hasCode(app.getCodeGenType(), app.getId());
    }

    /** 生成归属校验：查不到 / 已删除 → 40400；非本人 → 40300（管理员不能以管理员身份代生成） */
    private App getOwnedApp(Long userId, Long appId) {
        App app = appMapper.selectById(appId);
        ThrowUtils.throwIf(app == null || isDeleted(app), ErrorCode.NOT_FOUND_ERROR, "应用不存在");
        ThrowUtils.throwIf(!userId.equals(app.getUserId()), ErrorCode.NO_AUTH_ERROR, "无权访问该应用");
        return app;
    }

    /** 历史读取权限：查不到 / 已删除 → 40400；创建者或管理员可读，否则 → 40300 */
    private App getReadableApp(Long userId, String userRole, Long appId) {
        App app = appMapper.selectById(appId);
        ThrowUtils.throwIf(app == null || isDeleted(app), ErrorCode.NOT_FOUND_ERROR, "应用不存在");
        boolean owner = userId != null && userId.equals(app.getUserId());
        boolean admin = ADMIN_ROLE.equals(userRole);
        ThrowUtils.throwIf(!owner && !admin, ErrorCode.NO_AUTH_ERROR, "无权访问该应用");
        return app;
    }

    private static boolean isDeleted(App app) {
        return app.getDeleted() != null && app.getDeleted() == 1;
    }

    /** 失败收口（静默）：仅当本轮已落库（turn != null）时条件更新为 FAILED，异常不影响 SSE 返回 */
    private void markFailedQuietly(ChatMessageService.TurnMessages turn, String errorText) {
        if (turn == null) {
            return;
        }
        try {
            chatMessageService.finishTurnFailed(turn.assistantMessageId(), errorText);
        } catch (Exception e) {
            log.warn("对话失败状态收口异常 assistantMessageId={}: {}", turn.assistantMessageId(), e.getMessage());
        }
    }

    private static Long userMessageId(ChatMessageService.TurnMessages turn) {
        return turn == null ? null : turn.userMessageId();
    }

    private static Long assistantMessageId(ChatMessageService.TurnMessages turn) {
        return turn == null ? null : turn.assistantMessageId();
    }

    /** 安全推送 error：捕获推送异常只记日志 */
    private void safeSendError(SseEmitter emitter, int code, String message,
                               Long userMessageId, Long assistantMessageId) {
        try {
            SseHelper.sendError(emitter, code, message, userMessageId, assistantMessageId);
        } catch (Exception e) {
            log.warn("SSE error 事件推送失败 code={}: {}", code, e.getMessage());
        }
    }

    /** 安全推送 result：捕获推送异常只记日志 */
    private void safeSendResult(SseEmitter emitter, Object result) {
        try {
            SseHelper.sendResult(emitter, result);
        } catch (Exception e) {
            log.warn("SSE result 事件推送失败: {}", e.getMessage());
        }
    }

    /** 安全结束 SSE：仅在未 complete 时调用，异常只记日志 */
    private void safeComplete(SseEmitter emitter) {
        try {
            emitter.complete();
        } catch (Exception e) {
            log.debug("SSE complete 异常: {}", e.getMessage());
        }
    }
}
