package com.cg.cgaicodemother.controller;

import com.cg.cgaicodemother.common.PageResult;
import com.cg.cgaicodemother.common.Result;
import com.cg.cgaicodemother.context.UserContext;
import com.cg.cgaicodemother.dto.AppGenerateDTO;
import com.cg.cgaicodemother.dto.AppModifyDTO;
import com.cg.cgaicodemother.dto.AppRenameDTO;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.service.AppGenerationFacade;
import com.cg.cgaicodemother.service.AppService;
import com.cg.cgaicodemother.vo.AppDetailVO;
import com.cg.cgaicodemother.vo.AppFileVO;
import com.cg.cgaicodemother.vo.AppVO;
import com.cg.cgaicodemother.vo.PreviewVO;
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

import java.util.List;
import java.util.concurrent.Executor;

/**
 * AI 应用接口（路径不加 /api，context-path 已为 /api）。
 *
 * <p>全部接口走 JWT 拦截器。生成/修改为 SSE 流式：
 * 在 Controller 同步取出 userId 作为参数传入异步任务，避免 ThreadLocal 跨线程丢失（方案 05 第 3.2 节）。
 */
@RestController
@RequestMapping("/app")
public class AppController {

    private final AppService appService;
    private final AppGenerationFacade appGenerationFacade;
    private final Executor aiGenerateExecutor;
    /** SSE 连接超时：覆盖「单次生成超时 ×（1 次首轮 + maxRetry 次重试）+ 缓冲」 */
    private final long sseTimeoutMillis;

    public AppController(AppService appService,
                         AppGenerationFacade appGenerationFacade,
                         @Qualifier("aiGenerateExecutor") Executor aiGenerateExecutor,
                         @Value("${ai.timeout-seconds:300}") long timeoutSeconds,
                         @Value("${ai.retry:2}") int maxRetry) {
        this.appService = appService;
        this.appGenerationFacade = appGenerationFacade;
        this.aiGenerateExecutor = aiGenerateExecutor;
        this.sseTimeoutMillis = (timeoutSeconds * (maxRetry + 1) + 30) * 1000L;
    }

    /** 创建应用（SSE 流式逐字打印） */
    @PostMapping("/generate")
    public SseEmitter generate(@Valid @RequestBody AppGenerateDTO dto) {
        Long userId = UserContext.getUserId();
        // 模式缺省 single（DTO 已校验只允许 single / multi）
        String mode = (dto.getMode() == null || dto.getMode().isBlank())
                ? AppGenerationTypeEnum.SINGLE.getCode() : dto.getMode();
        SseEmitter emitter = new SseEmitter(sseTimeoutMillis);
        aiGenerateExecutor.execute(() -> appGenerationFacade.generate(userId, dto.getRequirement(), mode, emitter));
        return emitter;
    }

    /** 继续修改应用（SSE 流式） */
    @PostMapping("/{appId}/modify")
    public SseEmitter modify(@PathVariable Long appId, @Valid @RequestBody AppModifyDTO dto) {
        Long userId = UserContext.getUserId();
        Boolean confirm = dto.getConfirmOverwrite();
        if (confirm == null || !confirm) {
            // 未确认覆盖：直接返回 emitter 推一个 error 事件（保持 SSE 契约）
            SseEmitter emitter = new SseEmitter(sseTimeoutMillis);
            try {
                emitter.send(SseEmitter.event().name("error")
                        .data(java.util.Map.of("code", 40010, "message", "请先确认覆盖当前代码")));
                emitter.complete();
            } catch (Exception ignored) {
            }
            return emitter;
        }
        SseEmitter emitter = new SseEmitter(sseTimeoutMillis);
        aiGenerateExecutor.execute(() -> appGenerationFacade.modify(userId, appId, dto.getRequirement(), emitter));
        return emitter;
    }

    /** 我的应用列表（分页） */
    @GetMapping("/list")
    public Result<PageResult<AppVO>> list(@RequestParam(defaultValue = "1") int pageNum,
                                          @RequestParam(defaultValue = "10") int pageSize) {
        Long userId = UserContext.getUserId();
        return Result.success(appService.list(userId, pageNum, pageSize));
    }

    /** 应用详情（含源码） */
    @GetMapping("/{appId}")
    public Result<AppDetailVO> detail(@PathVariable Long appId) {
        Long userId = UserContext.getUserId();
        return Result.success(appService.detail(userId, appId));
    }

    /** 预览（内联 HTML） */
    @GetMapping("/{appId}/preview")
    public Result<PreviewVO> preview(@PathVariable Long appId) {
        Long userId = UserContext.getUserId();
        return Result.success(appService.preview(userId, appId));
    }

    /** 源码（原始文件） */
    @GetMapping("/{appId}/source")
    public Result<List<AppFileVO>> source(@PathVariable Long appId) {
        Long userId = UserContext.getUserId();
        return Result.success(appService.source(userId, appId));
    }

    /** 重命名 */
    @PostMapping("/{appId}/rename")
    public Result<Boolean> rename(@PathVariable Long appId, @Valid @RequestBody AppRenameDTO dto) {
        Long userId = UserContext.getUserId();
        appService.rename(userId, appId, dto.getAppName());
        return Result.success(true);
    }

    /** 删除 */
    @PostMapping("/{appId}/delete")
    public Result<Boolean> delete(@PathVariable Long appId) {
        Long userId = UserContext.getUserId();
        appService.delete(userId, appId);
        return Result.success(true);
    }
}
