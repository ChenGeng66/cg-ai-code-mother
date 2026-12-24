package com.cg.cgaicodemother.service;

import cn.hutool.core.util.StrUtil;
import com.cg.cgaicodemother.ai.dto.GeneratedCode;
import com.cg.cgaicodemother.dto.ChatToGenCodeDTO;
import com.cg.cgaicodemother.entity.App;
import com.cg.cgaicodemother.entity.ChatMessage;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.exception.ThrowUtils;
import com.cg.cgaicodemother.mapper.AppMapper;
import com.cg.cgaicodemother.service.ai.AiGenerationService;
import com.cg.cgaicodemother.service.ai.AppCodeStorage;
import com.cg.cgaicodemother.service.ai.GenerateRateLimiter;
import com.cg.cgaicodemother.service.ai.SseHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 应用对话生成门面（方案 08 第 5.3 节）：统一「对话生成 + 保存」编排，基于本期 app 表。
 *
 * <p>与旧 {@link AppGenerationFacade} 同构，但不改旧链路：
 * <ul>
 *     <li>首次/继续由 app.generated 判断（hasCode 兜底）；</li>
 *     <li>复用 AiGenerationService 做 AI 调用/逐字推送/校验/重试；</li>
 *     <li>落盘走新目录规则的 AppCodeStorage；回写 generated/editTime；对话落库；</li>
 *     <li>所有异常转 SSE error + complete，限流在 finally 释放，失败不写脏数据。</li>
 * </ul>
 */
@Service
public class AppChatFacade {

    private final AppMapper appMapper;
    private final AiGenerationService aiGenerationService;
    private final AppCodeStorage appCodeStorage;
    private final GenerateRateLimiter rateLimiter;
    private final ChatMessageService chatMessageService;

    public AppChatFacade(AppMapper appMapper,
                         AiGenerationService aiGenerationService,
                         AppCodeStorage appCodeStorage,
                         GenerateRateLimiter rateLimiter,
                         ChatMessageService chatMessageService) {
        this.appMapper = appMapper;
        this.aiGenerationService = aiGenerationService;
        this.appCodeStorage = appCodeStorage;
        this.rateLimiter = rateLimiter;
        this.chatMessageService = chatMessageService;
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
        try {
            App app = getOwnedApp(userId, dto.getAppId());
            AppGenerationTypeEnum type = AppGenerationTypeEnum.fromCode(app.getCodeGenType());

            if (!rateLimiter.tryAcquire(userId)) {
                SseHelper.sendError(emitter, ErrorCode.TOO_MANY_REQUESTS_ERROR.getCode(), "已有生成任务在进行中");
                emitter.complete();
                return;
            }
            acquired = true;

            boolean first = isFirstGeneration(app);
            SseHelper.sendStatus(emitter, "GENERATING",
                    first ? "AI 正在生成代码..." : "AI 正在优化代码...");

            GeneratedCode code;
            String requirement;
            if (first) {
                // 首次：message 优先，为空回退 initPrompt（保证「系统自动用初始提示词」语义）
                requirement = StrUtil.isBlank(dto.getMessage()) ? app.getInitPrompt() : dto.getMessage();
                ThrowUtils.throwIf(StrUtil.isBlank(requirement), ErrorCode.APP_REQUIREMENT_ERROR, "需求不能为空");
                code = aiGenerationService.generate(requirement, type, emitter);
            } else {
                // 继续：message 必填，读当前代码 + 本轮需求覆盖式重生成
                requirement = dto.getMessage();
                ThrowUtils.throwIf(StrUtil.isBlank(requirement), ErrorCode.APP_REQUIREMENT_ERROR, "需求不能为空");
                String currentCode = appCodeStorage.readCodeJson(type.getCode(), app.getId());
                code = aiGenerationService.modify(currentCode, requirement, type, emitter);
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

            chatMessageService.recordPair(app.getId(), requirement, code.summary());

            SseHelper.sendResult(emitter, Map.of(
                    "appId", app.getId(),
                    "mode", type.getCode(),
                    "summary", code.summary() == null ? "" : code.summary()
            ));
            emitter.complete();
        } catch (BusinessException e) {
            SseHelper.sendError(emitter, e.getCode(), e.getMessage());
            emitter.complete();
        } catch (Exception e) {
            SseHelper.sendError(emitter, ErrorCode.AI_CALL_ERROR.getCode(), "生成失败: " + e.getMessage());
            emitter.complete();
        } finally {
            if (acquired) {
                rateLimiter.release(userId);
            }
        }
    }

    /** 对话历史（归属校验后按 id 正序返回） */
    public List<ChatMessage> listMessages(Long userId, Long appId) {
        getOwnedApp(userId, appId);
        return chatMessageService.listByApp(appId);
    }

    /** 首次判断：generated==0 或目录无 index.html（兜底） */
    private boolean isFirstGeneration(App app) {
        Integer generated = app.getGenerated();
        if (generated == null || generated == 0) {
            return true;
        }
        return !appCodeStorage.hasCode(app.getCodeGenType(), app.getId());
    }

    /** 归属校验：查不到 / 已删除 → 40400；非本人 → 40300（复用 App 实体 deleted 豁免写法） */
    private App getOwnedApp(Long userId, Long appId) {
        App app = appMapper.selectById(appId);
        ThrowUtils.throwIf(app == null || (app.getDeleted() != null && app.getDeleted() == 1),
                ErrorCode.NOT_FOUND_ERROR, "应用不存在");
        ThrowUtils.throwIf(!userId.equals(app.getUserId()), ErrorCode.NO_AUTH_ERROR, "无权访问该应用");
        return app;
    }
}
