package com.cg.cgaicodemother.service;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.cg.cgaicodemother.ai.dto.GeneratedCode;
import com.cg.cgaicodemother.ai.dto.ProjectGenResult;
import com.cg.cgaicodemother.dto.ChatToGenCodeDTO;
import com.cg.cgaicodemother.dto.VisualSelectionDTO;
import com.cg.cgaicodemother.entity.App;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.enums.BuildStatusEnum;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.exception.ThrowUtils;
import com.cg.cgaicodemother.mapper.AppMapper;
import com.cg.cgaicodemother.service.ai.AiGenerationService;
import com.cg.cgaicodemother.service.ai.AppCodeStorage;
import com.cg.cgaicodemother.service.ai.GenerateRateLimiter;
import com.cg.cgaicodemother.service.ai.SseHelper;
import com.cg.cgaicodemother.service.project.AppBuildService;
import com.cg.cgaicodemother.service.project.AppBuildStorage;
import com.cg.cgaicodemother.service.project.ProjectCodeStorage;
import com.cg.cgaicodemother.service.project.ProjectGenerationService;
import com.cg.cgaicodemother.service.visual.VisualSelectionPromptBuilder;
import com.cg.cgaicodemother.utils.ToolCallJsonUtils;
import com.cg.cgaicodemother.utils.VisualSelectionJsonUtils;
import com.cg.cgaicodemother.vo.ChatHistoryVO;
import com.cg.cgaicodemother.vo.ToolCallVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 应用对话生成门面（方案 15 第四、五章；方案 18 3.8 分流）：统一「对话生成 + 两阶段落库 + 记忆装配 + 保存」编排。
 *
 * <p>两阶段占位落库：通过前置校验进入生成后，同事务写 user + assistant(GENERATING)；
 * 生成成功 / 失败都条件更新 assistant 占位并携带真实消息 id 推送 SSE；前置校验失败不落库。
 * 所有推送通过 safeXxx 捕获异常只记日志，保证「推送失败 / 浏览器断开」不影响消息状态收口与限流释放。
 *
 * <p>按 {@code codeGenType} 分流：
 * <ul>
 *     <li>原生（single / multi）：旧链路不变，SSE code 逐字推送；</li>
 *     <li>工程项目（vue，方案 18）：构建中前置 40903（不落库不占限流）→ 工具调用生成（SSE text / tool）
 *     → 保存到 app-code/vue_{appId} → 重置构建状态并清旧产物 → 记录轨迹 → 自动触发构建。</li>
 * </ul>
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
    private final ProjectCodeStorage projectCodeStorage;
    private final ProjectGenerationService projectGenerationService;
    private final AppBuildStorage appBuildStorage;
    private final AppBuildService appBuildService;

    public AppChatFacade(AppMapper appMapper,
                         AiGenerationService aiGenerationService,
                         AppCodeStorage appCodeStorage,
                         GenerateRateLimiter rateLimiter,
                         ChatMessageService chatMessageService,
                         ChatMemoryService chatMemoryService,
                         ProjectCodeStorage projectCodeStorage,
                         ProjectGenerationService projectGenerationService,
                         AppBuildStorage appBuildStorage,
                         AppBuildService appBuildService) {
        this.appMapper = appMapper;
        this.aiGenerationService = aiGenerationService;
        this.appCodeStorage = appCodeStorage;
        this.rateLimiter = rateLimiter;
        this.chatMessageService = chatMessageService;
        this.chatMemoryService = chatMemoryService;
        this.projectCodeStorage = projectCodeStorage;
        this.projectGenerationService = projectGenerationService;
        this.appBuildStorage = appBuildStorage;
        this.appBuildService = appBuildService;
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
        boolean project = false;
        ChatMessageService.TurnMessages turn = null;
        // 工程项目工具调用轨迹（原生应用保持为空，不写入 toolCalls）
        List<ToolCallVO> trace = new ArrayList<>();
        try {
            App app = getOwnedApp(userId, dto.getAppId());
            AppGenerationTypeEnum type = AppGenerationTypeEnum.fromCode(app.getCodeGenType());
            project = type.isProject();

            // 工程项目：构建中禁止再生成（前置失败不落库、不占限流；方案 18 3.8 / 4.4）
            if (project && BuildStatusEnum.BUILDING.matches(app.getBuildStatus())) {
                safeSendError(emitter, ErrorCode.BUILD_IN_PROGRESS.getCode(),
                        ErrorCode.BUILD_IN_PROGRESS.getMessage(), null, null);
                return;
            }

            // 首次/继续判断与选中元素校验（前置失败不落库、不占限流）
            boolean first = project ? isFirstProjectGeneration(app) : isFirstGeneration(app);
            VisualSelectionDTO selection = normalizeVisualSelection(dto, first);
            String selectionJson = selection == null ? null : VisualSelectionJsonUtils.toJson(selection);
            String selectionBlock = selection == null ? "" : VisualSelectionPromptBuilder.buildBlock(selection);

            // 限流失败不落库（42900）；Redis 异常由 tryAcquire 抛 50300，同样不落库
            if (!rateLimiter.tryAcquire(userId)) {
                safeSendError(emitter, ErrorCode.TOO_MANY_REQUESTS_ERROR.getCode(), "已有生成任务在进行中", null, null);
                return;
            }
            acquired = true;

            String requirement = resolveRequirement(first, dto, app);
            // 记忆装配在 startTurn 之前：当前轮尚未成功，不会进入记忆
            String memory = first ? null
                    : StrUtil.blankToDefault(chatMemoryService.buildMemory(app.getId()),
                    ChatMemoryService.NO_MEMORY_PLACEHOLDER);

            // 进入生成：受理即落库（user + assistant GENERATING 占位）
            turn = chatMessageService.startTurn(app.getId(), requirement, selectionJson);

            if (project) {
                handleProjectGeneration(app, type, first, requirement, memory, selectionBlock, turn, trace, emitter);
            } else {
                handleNativeGeneration(app, type, first, requirement, memory, selectionBlock, turn, emitter);
            }
        } catch (BusinessException e) {
            // 已受理的失败：收口为 FAILED 并带消息 id 推 SSE；前置失败 turn 为 null，不落库
            markFailedQuietly(turn, e.getMessage(), project ? ToolCallJsonUtils.toJson(trace) : null);
            safeSendError(emitter, e.getCode(), e.getMessage(), userMessageId(turn), assistantMessageId(turn));
        } catch (Exception e) {
            log.error("生成失败 appId={}", dto.getAppId(), e);
            // 未知异常不把内部文案落库 / 返回给前端，详细堆栈只进日志
            markFailedQuietly(turn, GENERIC_FAIL_MESSAGE, project ? ToolCallJsonUtils.toJson(trace) : null);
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

    // ==================== 原生（single / multi）链路：逻辑保持不变 ====================

    private void handleNativeGeneration(App app, AppGenerationTypeEnum type, boolean first,
                                        String requirement, String memory, String selectionBlock,
                                        ChatMessageService.TurnMessages turn, SseEmitter emitter) {
        safeSendStatus(emitter, "GENERATING", first ? "AI 正在生成代码..." : "AI 正在优化代码...");

        GeneratedCode code;
        if (first) {
            code = aiGenerationService.generate(requirement, type, emitter);
        } else {
            String currentCode = appCodeStorage.readCodeJson(type.getCode(), app.getId());
            code = aiGenerationService.modify(currentCode, requirement, memory, type, selectionBlock, emitter);
        }

        safeSendStatus(emitter, "SAVING", "正在保存代码...");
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
    }

    // ==================== 工程项目（vue）链路：方案 18 3.8 ====================

    private void handleProjectGeneration(App app, AppGenerationTypeEnum type, boolean first,
                                         String requirement, String memory, String selectionBlock,
                                         ChatMessageService.TurnMessages turn,
                                         List<ToolCallVO> trace, SseEmitter emitter) {
        safeSendStatus(emitter, "GENERATING", first ? "AI 正在生成工程项目..." : "AI 正在优化工程项目...");

        ProjectGenResult result = projectGenerationService.generate(
                first, app.getId(), requirement, memory, selectionBlock, emitter, trace);
        Path workDir = result.workDir();

        safeSendStatus(emitter, "SAVING", "正在保存工程代码...");
        try {
            if (first) {
                projectCodeStorage.saveFromDir(app.getId(), workDir);
            } else {
                projectCodeStorage.overwriteFromDir(app.getId(), workDir);
            }
        } catch (Exception e) {
            // 落盘失败回滚后清理残留临时目录（ProjectGenerationService 已成功返回，此处需自行清理）
            projectCodeStorage.deleteTemp(workDir);
            throw e;
        }
        // save/overwrite 内部完成目录移动；若目标已存在时内部转 overwrite，也已在其中移动
        projectCodeStorage.deleteTemp(workDir);

        // 保存新代码：generated=1、editTime、buildStatus=NOT_BUILT、清 buildTime/buildError（需显式 set null）
        LocalDateTime now = LocalDateTime.now();
        appMapper.update(null, new LambdaUpdateWrapper<App>()
                .eq(App::getId, app.getId())
                .set(App::getGenerated, 1)
                .set(App::getEditTime, now)
                .set(App::getBuildStatus, BuildStatusEnum.NOT_BUILT.getCode())
                .set(App::getBuildTime, null)
                .set(App::getBuildError, null));
        app.setGenerated(1);
        app.setEditTime(now);
        app.setBuildStatus(BuildStatusEnum.NOT_BUILT.getCode());
        app.setBuildTime(null);
        app.setBuildError(null);

        // 清旧构建产物与日志（BUILDING 时已禁止生成，此处安全）
        appBuildStorage.clearDistAndLog(app.getId());

        // 先落库收口（带工具调用轨迹），再触发自动构建与推送 SSE result
        // 消息正文 = 收尾总结（中间过程仅在流式阶段展示，不落库也不回显）
        String summary = result.summary() == null ? "" : result.summary();
        String content = StrUtil.isBlank(result.content()) ? summary : result.content();
        chatMessageService.finishTurnSuccess(turn.assistantMessageId(), content, ToolCallJsonUtils.toJson(trace));

        safeSendStatus(emitter, "BUILDING", "已保存工程代码，正在构建项目...");
        appBuildService.triggerAuto(app.getId());
        String buildStatus = BuildStatusEnum.BUILDING.getCode();
        try {
            App latest = appMapper.selectById(app.getId());
            if (latest != null && StrUtil.isNotBlank(latest.getBuildStatus())) {
                buildStatus = latest.getBuildStatus();
            }
        } catch (Exception e) {
            log.warn("查询构建状态失败 appId={}: {}", app.getId(), e.getMessage());
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("appId", app.getId());
        payload.put("codeGenType", type.getCode());
        payload.put("summary", summary);
        payload.put("content", content);
        payload.put("fileCount", result.fileCount());
        payload.put("userMessageId", turn.userMessageId());
        payload.put("assistantMessageId", turn.assistantMessageId());
        payload.put("buildStatus", buildStatus);
        safeSendResult(emitter, payload);
    }

    // ==================== 历史查询 ====================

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

    /**
     * 校验并归一化选中元素摘要（方案 21 4.3）：未传返回 null；首次生成 / 未填写需求 / 超限 → 40000。
     * 前置失败不落库、不占限流。
     */
    private VisualSelectionDTO normalizeVisualSelection(ChatToGenCodeDTO dto, boolean first) {
        VisualSelectionDTO raw = dto.getVisualSelection();
        if (raw == null) {
            return null;
        }
        if (first) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "首次生成不支持选择页面元素");
        }
        if (StrUtil.isBlank(dto.getMessage())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请填写修改需求");
        }
        VisualSelectionDTO normalized = raw.normalize();
        if (StrUtil.isBlank(normalized.getTag()) || exceedsSelectionLimit(normalized)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "选中元素信息不合法");
        }
        String json = VisualSelectionJsonUtils.toJson(normalized);
        if (json == null || json.length() > VisualSelectionDTO.MAX_TOTAL_JSON) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "选中元素信息不合法");
        }
        return normalized;
    }

    private static boolean exceedsSelectionLimit(VisualSelectionDTO s) {
        if (len(s.getTag()) > VisualSelectionDTO.MAX_TAG
                || len(s.getText()) > VisualSelectionDTO.MAX_TEXT
                || len(s.getId()) > VisualSelectionDTO.MAX_ID
                || len(s.getPath()) > VisualSelectionDTO.MAX_PATH
                || len(s.getRoute()) > VisualSelectionDTO.MAX_ROUTE
                || len(s.getPageTitle()) > VisualSelectionDTO.MAX_PAGE_TITLE) {
            return true;
        }
        if (s.getClasses() != null) {
            if (s.getClasses().size() > VisualSelectionDTO.MAX_CLASSES) {
                return true;
            }
            for (String c : s.getClasses()) {
                if (len(c) > VisualSelectionDTO.MAX_CLASS_LENGTH) {
                    return true;
                }
            }
        }
        if (s.getAttrs() != null) {
            if (s.getAttrs().size() > VisualSelectionDTO.MAX_ATTRS) {
                return true;
            }
            for (Map.Entry<String, String> entry : s.getAttrs().entrySet()) {
                if (entry.getValue() != null
                        && entry.getValue().length() > VisualSelectionDTO.MAX_ATTR_VALUE) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int len(String s) {
        return s == null ? 0 : s.length();
    }

    /** 原生首次判断：generated==0 或目录无 index.html（兜底） */
    private boolean isFirstGeneration(App app) {
        Integer generated = app.getGenerated();
        if (generated == null || generated == 0) {
            return true;
        }
        return !appCodeStorage.hasCode(app.getCodeGenType(), app.getId());
    }

    /** 工程项目首次判断：generated==0 或 app-code/vue_{appId}/index.html 不存在（兜底） */
    private boolean isFirstProjectGeneration(App app) {
        Integer generated = app.getGenerated();
        if (generated == null || generated == 0) {
            return true;
        }
        return !projectCodeStorage.hasCode(app.getId());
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
    private void markFailedQuietly(ChatMessageService.TurnMessages turn, String errorText, String toolCallsJson) {
        if (turn == null) {
            return;
        }
        try {
            chatMessageService.finishTurnFailed(turn.assistantMessageId(), errorText, toolCallsJson);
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

    /** 安全推送 status：捕获推送异常只记日志（浏览器断开不影响生成落库与限流释放） */
    private void safeSendStatus(SseEmitter emitter, String stage, String message) {
        try {
            SseHelper.sendStatus(emitter, stage, message);
        } catch (Exception e) {
            log.debug("SSE status 事件推送失败 stage={}: {}", stage, e.getMessage());
        }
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
