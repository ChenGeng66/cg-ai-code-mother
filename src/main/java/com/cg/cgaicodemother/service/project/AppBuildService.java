package com.cg.cgaicodemother.service.project;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.cg.cgaicodemother.context.UserContext;
import com.cg.cgaicodemother.entity.App;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.enums.BuildStatusEnum;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.exception.ThrowUtils;
import com.cg.cgaicodemother.mapper.AppMapper;
import com.cg.cgaicodemother.vo.BuildLogVO;
import com.cg.cgaicodemother.vo.BuildVO;
import com.cg.cgaicodemother.vo.ProjectPreviewVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * 工程项目构建编排服务（方案 18 4.4 / 4.5 / 5.2.2）。
 *
 * <p>状态机：NOT_BUILT →（手动/自动触发 + CAS）BUILDING → SUCCESS / FAILED；
 * SUCCESS / FAILED 可手动重新构建；BUILDING 期间禁止重复构建（40903）、生成（40903）、部署（40012）。
 *
 * <p>互斥：CAS SQL {@code markBuilding}（buildStatus &lt;&gt; 'BUILDING' AND isDelete=0）保证多实例安全；
 * 异步任务在 {@code projectBuildExecutor} 执行，调用独立 builder 容器构建并把日志与 dist 落盘。
 */
@Slf4j
@Service
public class AppBuildService {

    /** 单次日志增量读取字符上限（64K 字符） */
    private static final int MAX_LOG_CHUNK_CHARS = 64 * 1024;
    /** buildError 摘要最大长度（DB 列 VARCHAR(512)） */
    private static final int MAX_ERROR_LENGTH = 512;

    private final AppMapper appMapper;
    private final ProjectCodeStorage projectCodeStorage;
    private final AppBuildStorage appBuildStorage;
    private final BuildAgentClient buildAgentClient;
    private final PreviewTokenService previewTokenService;
    private final Executor projectBuildExecutor;
    private final String previewPublicBaseUrl;

    public AppBuildService(AppMapper appMapper,
                           ProjectCodeStorage projectCodeStorage,
                           AppBuildStorage appBuildStorage,
                           BuildAgentClient buildAgentClient,
                           PreviewTokenService previewTokenService,
                           @Qualifier("projectBuildExecutor") Executor projectBuildExecutor,
                           @Value("${preview.public-base-url:http://localhost:8125}") String previewPublicBaseUrl) {
        this.appMapper = appMapper;
        this.projectCodeStorage = projectCodeStorage;
        this.appBuildStorage = appBuildStorage;
        this.buildAgentClient = buildAgentClient;
        this.previewTokenService = previewTokenService;
        this.projectBuildExecutor = projectBuildExecutor;
        this.previewPublicBaseUrl = previewPublicBaseUrl;
    }

    // ==================== 接口服务方法 ====================

    /** 查询构建状态（所有者；仅工程项目） */
    public BuildVO status(Long appId) {
        Long userId = requireLoginUserId();
        App app = getOwnedApp(userId, appId);
        requireProject(app);
        return toBuildVO(app);
    }

    /** 手动重新构建（所有者）：BUILDING → 40903；无源码 → 40012；CAS 占位后异步执行 */
    public BuildVO build(Long appId) {
        Long userId = requireLoginUserId();
        App app = getOwnedApp(userId, appId);
        requireProject(app);
        ThrowUtils.throwIf(BuildStatusEnum.BUILDING.matches(app.getBuildStatus()), ErrorCode.BUILD_IN_PROGRESS);
        ThrowUtils.throwIf(!projectCodeStorage.hasCode(appId), ErrorCode.BUILD_NOT_READY, "还没有可构建的工程代码");
        int rows = appMapper.markBuilding(appId);
        ThrowUtils.throwIf(rows == 0, ErrorCode.BUILD_IN_PROGRESS);
        String jobId = IdUtil.getSnowflakeNextIdStr();
        try {
            projectBuildExecutor.execute(() -> doBuild(appId, jobId));
        } catch (RuntimeException e) {
            // 线程池拒绝：回退 FAILED，避免状态卡在 BUILDING
            log.warn("提交构建任务失败 appId={}: {}", appId, e.getMessage());
            markFailed(appId, "构建任务繁忙，请稍后再试");
            throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR, "构建任务繁忙，请稍后再试");
        }
        return new BuildVO(BuildStatusEnum.BUILDING.getCode(), null, null);
    }

    /** 读取构建日志增量（所有者；offset 为字符偏移；单次最多 64K 字符） */
    public BuildLogVO log(Long appId, long offset) {
        Long userId = requireLoginUserId();
        App app = getOwnedApp(userId, appId);
        requireProject(app);
        ThrowUtils.throwIf(offset < 0, ErrorCode.PARAMS_ERROR, "offset 不能为负数");
        String content = appBuildStorage.readLog(appId);
        int length = content.length();
        boolean building = BuildStatusEnum.BUILDING.matches(app.getBuildStatus());
        if (offset >= length) {
            return new BuildLogVO("", length, !building);
        }
        int start = (int) offset;
        int end = (int) Math.min((long) length, offset + MAX_LOG_CHUNK_CHARS);
        return new BuildLogVO(content.substring(start, end), end, !building);
    }

    /**
     * 获取构建产物预览地址（所有者）：仅 BUILDING 之外且 buildStatus=SUCCESS、dist/index.html 存在可换取；
     * token 短时有效（默认 2h）且绑定 buildTime（重新构建后旧 token 自动失效）。
     */
    public ProjectPreviewVO preview(Long appId) {
        Long userId = requireLoginUserId();
        App app = getOwnedApp(userId, appId);
        requireProject(app);
        ThrowUtils.throwIf(BuildStatusEnum.BUILDING.matches(app.getBuildStatus()),
                ErrorCode.BUILD_NOT_READY, "项目正在构建中，请稍候");
        ThrowUtils.throwIf(!BuildStatusEnum.SUCCESS.matches(app.getBuildStatus()) || app.getBuildTime() == null,
                ErrorCode.BUILD_NOT_READY, "项目构建成功后才能预览");
        ThrowUtils.throwIf(!appBuildStorage.hasDistIndex(appId),
                ErrorCode.BUILD_NOT_READY, "构建产物不存在，请重新构建");
        long buildTimeSeconds = app.getBuildTime().atZone(ZoneId.systemDefault()).toEpochSecond();
        PreviewTokenService.IssuedToken issued = previewTokenService.issue(appId, buildTimeSeconds);
        String base = StrUtil.removeSuffix(previewPublicBaseUrl, "/");
        String previewUrl = base + "/p/" + appId + "/" + issued.token() + "/";
        return new ProjectPreviewVO(previewUrl, issued.expiresAt());
    }

    // ==================== 触发入口 ====================

    /**
     * 生成/修改保存成功后自动触发构建：CAS → 提交异步任务；
     * 不抛业务异常（失败只记日志并回退 FAILED），不阻断对话生成主流程。
     */
    public void triggerAuto(Long appId) {
        try {
            App app = appMapper.selectById(appId);
            if (app == null || isDeleted(app)) {
                return;
            }
            if (!AppGenerationTypeEnum.VUE.getCode().equals(app.getCodeGenType())) {
                return;
            }
            if (BuildStatusEnum.BUILDING.matches(app.getBuildStatus())) {
                return;
            }
            int rows = appMapper.markBuilding(appId);
            if (rows == 0) {
                return;
            }
            String jobId = IdUtil.getSnowflakeNextIdStr();
            try {
                projectBuildExecutor.execute(() -> doBuild(appId, jobId));
            } catch (RuntimeException e) {
                log.warn("自动触发构建提交失败（线程池拒绝） appId={}: {}", appId, e.getMessage());
                markFailed(appId, "构建任务繁忙，请稍后再试");
            }
        } catch (Exception e) {
            log.warn("自动触发构建失败 appId={}: {}", appId, e.getMessage());
            try {
                markFailed(appId, "触发构建失败，请稍后重试");
            } catch (Exception ignored) {
                // 静默
            }
        }
    }

    // ==================== 异构建任务 ====================

    /** 异步构建任务：重置目录 → 读源码 → 调 builder → 落 dist/回写状态；任何异常均置 FAILED */
    private void doBuild(Long appId, String jobId) {
        try {
            App app = appMapper.selectById(appId);
            if (app == null || isDeleted(app)) {
                // 构建期间应用被删除：清理 build 目录，不再回写状态
                appBuildStorage.delete(appId);
                return;
            }
            appBuildStorage.resetForBuild(appId, jobId);

            List<ProjectCodeStorage.ProjectFile> files;
            try {
                files = projectCodeStorage.readAllFiles(appId);
            } catch (Exception e) {
                markFailed(appId, "读取工程源码失败：" + e.getMessage());
                return;
            }
            if (files.isEmpty()) {
                markFailed(appId, "工程源码为空，无法构建");
                return;
            }

            BuildAgentClient.BuildResult result;
            try {
                result = buildAgentClient.build(jobId, appId, files,
                        line -> appBuildStorage.appendLog(appId, line));
            } catch (Exception e) {
                markFailed(appId, StrUtil.blankToDefault(e.getMessage(), "构建服务调用失败"));
                return;
            }

            // 构建期间可能被删除：不再写状态并清理目录
            App latest = appMapper.selectById(appId);
            if (latest == null || isDeleted(latest)) {
                appBuildStorage.delete(appId);
                return;
            }
            if (!result.ok()) {
                markFailed(appId, StrUtil.blankToDefault(result.error(), "构建失败"));
                return;
            }
            boolean hasIndex = result.files().stream().anyMatch(f -> "index.html".equals(f.path()));
            if (!hasIndex) {
                markFailed(appId, "构建产物校验失败：缺少 index.html");
                return;
            }
            try {
                appBuildStorage.writeDist(appId, result.files());
            } catch (Exception e) {
                markFailed(appId, "构建产物保存失败：" + e.getMessage());
                return;
            }
            int rows = appMapper.update(null, new LambdaUpdateWrapper<App>()
                    .eq(App::getId, appId)
                    .eq(App::getBuildStatus, BuildStatusEnum.BUILDING.getCode())
                    .set(App::getBuildStatus, BuildStatusEnum.SUCCESS.getCode())
                    .set(App::getBuildTime, LocalDateTime.now())
                    .set(App::getBuildError, null));
            if (rows == 0) {
                // 状态已被改变（应用被删除等）：清理刚落盘的产物
                App check = appMapper.selectById(appId);
                if (check == null || isDeleted(check)) {
                    appBuildStorage.delete(appId);
                }
            } else {
                appBuildStorage.appendLog(appId, "[build] 构建成功，产物文件 " + result.files().size() + " 个");
            }
        } catch (Exception e) {
            log.error("构建任务执行异常 appId={}", appId, e);
            markFailed(appId, "构建异常：" + (e.getMessage() == null ? "系统错误" : e.getMessage()));
        }
    }

    /** 回写 FAILED（仅 BUILDING 状态）+ 构建时间 + 错误摘要（≤512）+ 追加一行日志 */
    private void markFailed(Long appId, String error) {
        String message = truncate(error, MAX_ERROR_LENGTH);
        appBuildStorage.appendLog(appId, "[build] 构建失败：" + message);
        try {
            appMapper.update(null, new LambdaUpdateWrapper<App>()
                    .eq(App::getId, appId)
                    .eq(App::getBuildStatus, BuildStatusEnum.BUILDING.getCode())
                    .set(App::getBuildStatus, BuildStatusEnum.FAILED.getCode())
                    .set(App::getBuildTime, LocalDateTime.now())
                    .set(App::getBuildError, message));
        } catch (Exception e) {
            log.warn("回写构建失败状态异常 appId={}: {}", appId, e.getMessage());
        }
    }

    private BuildVO toBuildVO(App app) {
        String status = StrUtil.blankToDefault(app.getBuildStatus(), BuildStatusEnum.NOT_BUILT.getCode());
        return new BuildVO(status, app.getBuildTime(), app.getBuildError());
    }

    /** 仅工程项目支持构建相关操作 */
    private void requireProject(App app) {
        ThrowUtils.throwIf(!AppGenerationTypeEnum.VUE.getCode().equals(app.getCodeGenType()),
                ErrorCode.PARAMS_ERROR, "仅工程项目支持构建");
    }

    /** 用户归属校验：查不到 / 已删除 → 40400；非本人 → 40300 */
    private App getOwnedApp(Long userId, Long appId) {
        App app = appMapper.selectById(appId);
        ThrowUtils.throwIf(app == null || isDeleted(app), ErrorCode.NOT_FOUND_ERROR, "应用不存在");
        ThrowUtils.throwIf(!userId.equals(app.getUserId()), ErrorCode.NO_AUTH_ERROR, "无权访问该应用");
        return app;
    }

    private static boolean isDeleted(App app) {
        return app.getDeleted() != null && app.getDeleted() == 1;
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        String oneLine = s.replaceAll("\\s+", " ").trim();
        return oneLine.length() <= max ? oneLine : oneLine.substring(0, max);
    }

    private Long requireLoginUserId() {
        Long userId = UserContext.getUserId();
        ThrowUtils.throwIf(userId == null, ErrorCode.NOT_LOGIN_ERROR);
        return userId;
    }
}
