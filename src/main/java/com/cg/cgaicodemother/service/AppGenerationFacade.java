package com.cg.cgaicodemother.service;

import com.cg.cgaicodemother.ai.dto.GeneratedCode;
import com.cg.cgaicodemother.entity.AiApp;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.mapper.AiAppMapper;
import com.cg.cgaicodemother.service.ai.AiGenerationService;
import com.cg.cgaicodemother.service.ai.CodeStorage;
import com.cg.cgaicodemother.service.ai.GenerateRateLimiter;
import com.cg.cgaicodemother.service.ai.SseHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * AI 应用生成门面（Facade）：统一「生成 + 保存」的完整编排。
 *
 * <p>职责边界：
 * <ul>
 *     <li>生成/修改入口：参数归一化 → 限流 → AI 流式生成（内部做校验与重试，逐字推 SSE）；</li>
 *     <li>保存编排：先写临时目录 → 数据库留痕/回写元数据 → 原子移动为正式目录；</li>
 *     <li>失败补偿：创建失败删除记录并清理临时目录，修改失败恢复原目录，保证不产生脏数据；</li>
 *     <li>所有异常都转成 SSE error 事件，避免异步线程异常逃逸导致连接不关闭。</li>
 * </ul>
 * 具体的 AI 调用、文件读写、CRUD 分别由 AiGenerationService、CodeStorage、AppService 完成。
 */
@Service
public class AppGenerationFacade {

    private final AiAppMapper aiAppMapper;
    private final AiGenerationService aiGenerationService;
    private final CodeStorage codeStorage;
    private final GenerateRateLimiter rateLimiter;
    private final AppService appService;

    public AppGenerationFacade(AiAppMapper aiAppMapper,
                               AiGenerationService aiGenerationService,
                               CodeStorage codeStorage,
                               GenerateRateLimiter rateLimiter,
                               AppService appService) {
        this.aiAppMapper = aiAppMapper;
        this.aiGenerationService = aiGenerationService;
        this.codeStorage = codeStorage;
        this.rateLimiter = rateLimiter;
        this.appService = appService;
    }

    /**
     * 创建应用（SSE 流式）：生成代码 → 落盘 → 写入元数据。
     *
     * @param userId      当前登录用户
     * @param requirement 自然语言需求
     * @param mode        生成模式编码（single / multi，缺省按 single 处理）
     * @param emitter     SSE 通道
     */
    public void generate(Long userId, String requirement, String mode, SseEmitter emitter) {
        boolean acquired = false;
        try {
            if (mode == null || mode.isBlank()) {
                mode = AppGenerationTypeEnum.SINGLE.getCode();
            }
            // 入口处完成枚举转换与校验，后续全链路使用枚举
            AppGenerationTypeEnum type = AppGenerationTypeEnum.fromCode(mode);
            if (type.isProject()) {
                // 旧 ai_app 链路仅支持 single / multi；工程项目走 app 表 + 工作台链路（方案 18 3.8）
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "mode 只能为 single 或 multi");
            }

            if (!rateLimiter.tryAcquire(userId)) {
                SseHelper.sendError(emitter, ErrorCode.TOO_MANY_REQUESTS_ERROR.getCode(), "已有生成任务在进行中");
                emitter.complete();
                return;
            }
            acquired = true;
            SseHelper.sendStatus(emitter, "GENERATING", "AI 正在生成代码...");
            GeneratedCode code = aiGenerationService.generate(requirement, type, emitter);

            SseHelper.sendStatus(emitter, "SAVING", "正在保存代码...");
            // 先落库拿 appId（正式目录依赖 appId），再落盘；落盘失败补偿删除记录
            AiApp app = new AiApp();
            app.setUserId(userId);
            app.setAppName("未命名应用");
            app.setGenerateMode(type.getCode());
            app.setCodeDir("");
            app.setFileManifest("[]");
            aiAppMapper.insert(app);

            String manifest;
            try {
                manifest = codeStorage.save(userId, app.getId(), code);
            } catch (Exception e) {
                aiAppMapper.deleteById(app.getId());
                throw e;
            }
            app.setCodeDir(userId + "/" + app.getId());
            app.setFileManifest(manifest);
            aiAppMapper.updateById(app);

            SseHelper.sendResult(emitter, java.util.Map.of(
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

    /**
     * 继续修改应用（SSE 流式，覆盖式重生成）：读旧码 → AI 重生成 → 原子覆盖。
     *
     * @param userId      当前登录用户
     * @param appId       应用ID
     * @param requirement 修改需求
     * @param emitter     SSE 通道
     */
    public void modify(Long userId, Long appId, String requirement, SseEmitter emitter) {
        boolean acquired = false;
        try {
            // 归属校验与限流必须在 try 内：它们在异步线程执行，抛异常需转成 SSE error 事件，
            // 否则异常逃出线程导致 emitter 永不 complete、前端一直 loading。
            AiApp app = appService.getOwnedApp(userId, appId);
            AppGenerationTypeEnum type = AppGenerationTypeEnum.fromCode(app.getGenerateMode());
            if (type.isProject()) {
                // 旧 ai_app 链路不支持工程项目（方案 18 3.8）
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "mode 只能为 single 或 multi");
            }
            if (!rateLimiter.tryAcquire(userId)) {
                SseHelper.sendError(emitter, ErrorCode.TOO_MANY_REQUESTS_ERROR.getCode(), "已有生成任务在进行中");
                emitter.complete();
                return;
            }
            acquired = true;
            SseHelper.sendStatus(emitter, "GENERATING", "AI 正在重新生成代码...");
            // 读当前代码作为修改上下文
            List<CodeStorage.AppFile> files = codeStorage.readFiles(userId, appId);
            String currentCode = buildCurrentCodeJson(type.getCode(), files);

            GeneratedCode code = aiGenerationService.modify(currentCode, requirement, type, emitter);

            SseHelper.sendStatus(emitter, "SAVING", "正在覆盖保存代码...");
            String manifest = codeStorage.overwrite(userId, appId, code);
            app.setGenerateMode(type.getCode());
            app.setFileManifest(manifest);
            aiAppMapper.updateById(app);

            SseHelper.sendResult(emitter, java.util.Map.of(
                    "appId", app.getId(),
                    "mode", type.getCode(),
                    "summary", code.summary() == null ? "" : code.summary()
            ));
            emitter.complete();
        } catch (BusinessException e) {
            SseHelper.sendError(emitter, e.getCode(), e.getMessage());
            emitter.complete();
        } catch (Exception e) {
            SseHelper.sendError(emitter, ErrorCode.AI_CALL_ERROR.getCode(), "修改失败: " + e.getMessage());
            emitter.complete();
        } finally {
            if (acquired) {
                rateLimiter.release(userId);
            }
        }
    }

    /** 把当前代码拼成 JSON 字符串作为修改上下文 */
    private String buildCurrentCodeJson(String mode, List<CodeStorage.AppFile> files) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"mode\":\"").append(mode).append("\",\"files\":[");
        for (int i = 0; i < files.size(); i++) {
            if (i > 0) {
                sb.append(",");
            }
            CodeStorage.AppFile f = files.get(i);
            sb.append("{\"path\":\"").append(f.path()).append("\",\"content\":\"")
                    .append(escapeJson(f.content())).append("\"}");
        }
        sb.append("]}");
        return sb.toString();
    }

    /** 转义为合法 JSON 字符串内容 */
    private String escapeJson(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
