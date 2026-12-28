package com.cg.cgaicodemother.service;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.cg.cgaicodemother.context.UserContext;
import com.cg.cgaicodemother.entity.App;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.enums.BuildStatusEnum;
import com.cg.cgaicodemother.enums.DeployStatusEnum;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.exception.ThrowUtils;
import com.cg.cgaicodemother.mapper.AppMapper;
import com.cg.cgaicodemother.service.ai.AppCodeStorage;
import com.cg.cgaicodemother.service.ai.AppDeployStorage;
import com.cg.cgaicodemother.service.project.AppBuildStorage;
import com.cg.cgaicodemother.vo.DeployVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.concurrent.Executor;

/**
 * 应用部署编排服务（方案 10 第五章）。
 *
 * <p>职责：归属校验 → 已生成校验 → 原子占位 DEPLOYING → 异步复制部署副本 → 回写 DEPLOYED/FAILED；
 * 以及取消部署（下线）、部署状态查询、管理员强制下线。
 *
 * <p>状态机：NOT_DEPLOYED → DEPLOYING → DEPLOYED / FAILED；FAILED 可重试；DEPLOYED 可重新部署；
 * 下线/删除回到 NOT_DEPLOYED。DEPLOYING 期间禁止重复发起与下线（40902），避免状态竞态。
 */
@Slf4j
@Service
public class AppDeployService {

    private final AppMapper appMapper;
    private final AppCodeStorage appCodeStorage;
    private final AppDeployStorage appDeployStorage;
    private final AppBuildStorage appBuildStorage;
    private final Executor deployExecutor;
    private final String publicBaseUrl;

    public AppDeployService(AppMapper appMapper,
                            AppCodeStorage appCodeStorage,
                            AppDeployStorage appDeployStorage,
                            AppBuildStorage appBuildStorage,
                            @Qualifier("deployExecutor") Executor deployExecutor,
                            @Value("${deploy.public-base-url:http://localhost:8090}") String publicBaseUrl) {
        this.appMapper = appMapper;
        this.appCodeStorage = appCodeStorage;
        this.appDeployStorage = appDeployStorage;
        this.appBuildStorage = appBuildStorage;
        this.deployExecutor = deployExecutor;
        this.publicBaseUrl = publicBaseUrl;
    }

    /**
     * 部署 / 重新部署（异步）：校验通过后置 DEPLOYING 并提交部署任务，立即返回当前状态。
     * 前端拿到 DEPLOYING 后轮询 {@link #status(Long)} 直到 DEPLOYED / FAILED。
     */
    public DeployVO deploy(Long appId) {
        Long userId = requireLoginUserId();
        App app = getOwnedApp(userId, appId);

        boolean generated = app.getGenerated() != null && app.getGenerated() == 1;
        AppGenerationTypeEnum type = AppGenerationTypeEnum.of(app.getCodeGenType());
        if (type != null && type.isProject()) {
            // 工程项目：部署的是构建产物 dist，需构建成功（方案 18 6.1）
            ThrowUtils.throwIf(BuildStatusEnum.BUILDING.matches(app.getBuildStatus()),
                    ErrorCode.BUILD_NOT_READY, "项目正在构建中，请稍候");
            ThrowUtils.throwIf(!BuildStatusEnum.SUCCESS.matches(app.getBuildStatus())
                            || !appBuildStorage.hasDistIndex(appId),
                    ErrorCode.BUILD_NOT_READY, "项目构建成功后才能部署");
        } else {
            // 原生应用：沿用既有「已生成 + 代码存在」校验
            ThrowUtils.throwIf(!generated || !appCodeStorage.hasCode(app.getCodeGenType(), appId),
                    ErrorCode.DEPLOY_NOT_READY);
        }
        ThrowUtils.throwIf(DeployStatusEnum.DEPLOYING.getCode().equals(app.getDeployStatus()),
                ErrorCode.DEPLOY_IN_PROGRESS);
        ThrowUtils.throwIf(StrUtil.isBlank(app.getDeployKey()), ErrorCode.OPERATION_ERROR, "应用部署标识缺失");

        // 原子占位：仅非 DEPLOYING 状态能进入 DEPLOYING（并发重复发起会在此被拒）
        int rows = appMapper.markDeploying(appId);
        ThrowUtils.throwIf(rows == 0, ErrorCode.DEPLOY_IN_PROGRESS);

        final String deployKey = app.getDeployKey();
        try {
            deployExecutor.execute(() -> doDeploy(appId, deployKey));
        } catch (RuntimeException e) {
            // 线程池提交异常：回退 FAILED，避免状态卡在 DEPLOYING
            markFailed(appId);
            throw new BusinessException(ErrorCode.DEPLOY_ERROR, "部署任务提交失败，请稍后重试");
        }
        return new DeployVO(DeployStatusEnum.DEPLOYING.getCode(), null, app.getDeployedTime());
    }

    /** 用户取消部署（下线）：删部署目录 + 状态回 NOT_DEPLOYED + 清空 deployedTime */
    public DeployVO offline(Long appId) {
        Long userId = requireLoginUserId();
        App app = getOwnedApp(userId, appId);
        return doOffline(app);
    }

    /** 管理员强制下线任意应用（不校验归属） */
    public DeployVO adminOffline(Long appId) {
        App app = getAnyApp(appId);
        return doOffline(app);
    }

    /** 查询部署状态 + 访问链接（归属校验；供前端轮询 DEPLOYING） */
    public DeployVO status(Long appId) {
        Long userId = requireLoginUserId();
        App app = getOwnedApp(userId, appId);
        return toVO(app);
    }

    /** 由 app 拼 DeployVO：状态 + 链接（仅 DEPLOYED 时有值）+ 部署时间 */
    public DeployVO toVO(App app) {
        String status = StrUtil.isBlank(app.getDeployStatus())
                ? DeployStatusEnum.NOT_DEPLOYED.getCode() : app.getDeployStatus();
        String url = DeployStatusEnum.DEPLOYED.getCode().equals(status)
                ? buildDeployUrl(app.getDeployKey()) : null;
        return new DeployVO(status, url, app.getDeployedTime());
    }

    /** 访问链接：public-base-url + / + deployKey + /（运行时拼出，不入库） */
    public String buildDeployUrl(String deployKey) {
        if (StrUtil.isBlank(deployKey)) {
            return null;
        }
        String base = StrUtil.removeSuffix(publicBaseUrl, "/");
        return base + "/" + deployKey + "/";
    }

    // ==================== 内部方法 ====================

    /** 异步部署任务：复制部署副本 → 成功置 DEPLOYED + deployedTime；失败置 FAILED */
    private void doDeploy(Long appId, String deployKey) {
        try {
            App app = appMapper.selectById(appId);
            if (app == null || isDeleted(app)) {
                // 部署期间应用被删除：清理部署目录，不再回写状态
                appDeployStorage.removeDeploy(deployKey);
                log.info("部署任务跳过：应用已删除 appId={}", appId);
                return;
            }
            appDeployStorage.deploy(app);
            App update = new App();
            update.setId(appId);
            update.setDeployStatus(DeployStatusEnum.DEPLOYED.getCode());
            update.setDeployedTime(LocalDateTime.now());
            int rows = appMapper.updateById(update);
            if (rows == 0) {
                // 应用在复制期间被删除：清理刚落盘的部署目录
                appDeployStorage.removeDeploy(deployKey);
                log.info("部署完成但应用已不存在，已清理部署目录 appId={}", appId);
            }
        } catch (Exception e) {
            log.warn("应用部署失败 appId={}: {}", appId, e.getMessage(), e);
            markFailed(appId);
        }
    }

    /** 回写 FAILED 并清空 deployedTime（状态表约定 FAILED 无部署时间） */
    private void markFailed(Long appId) {
        try {
            appMapper.update(null, new LambdaUpdateWrapper<App>()
                    .eq(App::getId, appId)
                    .set(App::getDeployStatus, DeployStatusEnum.FAILED.getCode())
                    .set(App::getDeployedTime, null));
        } catch (Exception e) {
            log.warn("回写部署失败状态异常 appId={}: {}", appId, e.getMessage());
        }
    }

    /** 下线公共流程：删部署目录 → 状态回 NOT_DEPLOYED + deployedTime=NULL（部署中拒绝，防竞态） */
    private DeployVO doOffline(App app) {
        ThrowUtils.throwIf(DeployStatusEnum.DEPLOYING.getCode().equals(app.getDeployStatus()),
                ErrorCode.DEPLOY_IN_PROGRESS, "部署进行中，暂不能下线");
        if (StrUtil.isNotBlank(app.getDeployKey())) {
            appDeployStorage.removeDeploy(app.getDeployKey());
        }
        int rows = appMapper.update(null, new LambdaUpdateWrapper<App>()
                .eq(App::getId, app.getId())
                .ne(App::getDeployStatus, DeployStatusEnum.DEPLOYING.getCode())
                .set(App::getDeployStatus, DeployStatusEnum.NOT_DEPLOYED.getCode())
                .set(App::getDeployedTime, null));
        ThrowUtils.throwIf(rows == 0, ErrorCode.DEPLOY_IN_PROGRESS, "部署进行中，暂不能下线");
        return new DeployVO(DeployStatusEnum.NOT_DEPLOYED.getCode(), null, null);
    }

    /** 用户归属校验：查不到 / 已删除 → 40400；非本人 → 40300 */
    private App getOwnedApp(Long userId, Long appId) {
        App app = appMapper.selectById(appId);
        ThrowUtils.throwIf(app == null || isDeleted(app), ErrorCode.NOT_FOUND_ERROR, "应用不存在");
        ThrowUtils.throwIf(!userId.equals(app.getUserId()), ErrorCode.NO_AUTH_ERROR, "无权操作该应用");
        return app;
    }

    /** 管理员查询：查不到 → 40400 */
    private App getAnyApp(Long appId) {
        App app = appMapper.selectById(appId);
        ThrowUtils.throwIf(app == null, ErrorCode.NOT_FOUND_ERROR, "应用不存在");
        return app;
    }

    private static boolean isDeleted(App app) {
        return app.getDeleted() != null && app.getDeleted() == 1;
    }

    private Long requireLoginUserId() {
        Long userId = UserContext.getUserId();
        ThrowUtils.throwIf(userId == null, ErrorCode.NOT_LOGIN_ERROR);
        return userId;
    }
}
