package com.cg.cgaicodemother.service.ai;

import cn.hutool.core.util.IdUtil;
import com.cg.cgaicodemother.entity.App;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.service.project.AppBuildStorage;
import com.cg.cgaicodemother.service.project.BuildAgentClient;
import com.cg.cgaicodemother.utils.AppCodeFileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 应用部署存储层（方案 10 第四章）：部署副本目录 {@code deploy/{deployKey}/}。
 *
 * <p>与源码目录解耦：部署只是把 {@code app-code/{codeGenType}_{appId}/} 里的白名单文件
 * 复制一份到 {@code deploy/{deployKey}/}，下线/重新部署只动部署副本，不碰源码。
 * nginx 容器只读挂载 uploads 卷，root 指向 {@code deploy/}，因此 app-code 源码不可达。
 *
 * <pre>
 *   {app.upload.dir}/deploy/{deployKey}/          部署目录（对外静态托管）
 *   {app.upload.dir}/tmp/{bizType}_{snowflakeId}/ 临时复制目录（与 deploy 同盘，可原子移动）
 * </pre>
 *
 * <p>原子性：先写临时目录 → 旧部署目录移到 tmp 备份 → 新目录原子改名到 deploy/{deployKey} → 删备份；
 * 任一步失败回滚，避免 nginx 读到半成品或重新部署失败把原线上目录弄丢。
 */
@Component
public class AppDeployStorage {

    private static final Logger log = LoggerFactory.getLogger(AppDeployStorage.class);

    /** deployKey 合法字符集（与 AppManageService 生成规则一致） */
    private static final Pattern DEPLOY_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9]{1,64}$");

    private final Path deployRoot;
    private final Path tempRoot;
    private final AppCodeStorage appCodeStorage;
    private final AppBuildStorage appBuildStorage;

    public AppDeployStorage(@Value("${app.upload.dir:./uploads}") String uploadDir,
                            AppCodeStorage appCodeStorage,
                            AppBuildStorage appBuildStorage) {
        Path uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
        this.deployRoot = uploadRoot.resolve("deploy");
        this.tempRoot = uploadRoot.resolve("tmp");
        this.appCodeStorage = appCodeStorage;
        this.appBuildStorage = appBuildStorage;
        try {
            Files.createDirectories(this.deployRoot);
            Files.createDirectories(this.tempRoot);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.DEPLOY_ERROR, "创建部署存储目录失败: " + e.getMessage());
        }
    }

    /**
     * 部署（或重新部署）：把当前代码复制到 {@code deploy/{deployKey}/}。
     *
     * <p>原生应用源为 {@code app-code/{codeGenType}_{appId}/} 白名单文本文件；
     * 工程项目（vue）源为构建产物 {@code build/{appId}/dist/}（字节文件，方案 18 6.2）。
     *
     * <p>先写临时目录 → 旧部署目录移备份 → 新目录原子改名 → 删备份；失败回滚，原线上目录保持不变。
     */
    public void deploy(App app) {
        String deployKey = app.getDeployKey();
        Path finalDir = deployDir(deployKey);
        AppGenerationTypeEnum type = AppGenerationTypeEnum.of(app.getCodeGenType());
        if (type == null) {
            throw new BusinessException(ErrorCode.DEPLOY_ERROR, "非法代码生成类型: " + app.getCodeGenType());
        }

        Path tmpDir = null;
        Path bakDir = null;
        boolean movedOld = false;
        try {
            tmpDir = AppCodeFileUtils.createTempDir(tempRoot, type);
            if (type.isProject()) {
                writeProjectDist(tmpDir, app);
            } else {
                // 原生：复用源码读取（内部已按模式白名单过滤 + 防穿越）
                List<AppCodeStorage.AppFile> files = appCodeStorage.readFiles(type.getCode(), app.getId());
                boolean hasIndex = files.stream().anyMatch(f -> "index.html".equals(f.path()));
                if (!hasIndex) {
                    throw new BusinessException(ErrorCode.DEPLOY_NOT_READY, "应用代码不存在，不能部署");
                }
                for (AppCodeStorage.AppFile file : files) {
                    Path target = AppCodeFileUtils.safeResolve(tmpDir, file.path(), type.getFilePathSet());
                    Files.writeString(target, file.content(), StandardCharsets.UTF_8);
                }
            }
            if (Files.exists(finalDir)) {
                bakDir = tempRoot.resolve("deploy-bak_" + deployKey + "_" + IdUtil.getSnowflakeNextIdStr());
                AppCodeFileUtils.moveDir(finalDir, bakDir);
                movedOld = true;
            }
            Files.createDirectories(deployRoot);
            AppCodeFileUtils.moveDir(tmpDir, finalDir);
            tmpDir = null;
            if (movedOld && bakDir != null) {
                AppCodeFileUtils.deleteRecursively(bakDir);
            }
        } catch (BusinessException e) {
            rollback(tmpDir, finalDir, bakDir, movedOld);
            throw e;
        } catch (IOException e) {
            rollback(tmpDir, finalDir, bakDir, movedOld);
            throw new BusinessException(ErrorCode.DEPLOY_ERROR, "部署文件复制失败: " + e.getMessage());
        }
    }

    /** 工程项目：把 build/{appId}/dist 的字节产物写入部署临时目录（保留二进制/字体/图片） */
    private void writeProjectDist(Path tmpDir, App app) throws IOException {
        List<BuildAgentClient.DistFile> distFiles = appBuildStorage.readDistFiles(app.getId());
        boolean hasIndex = distFiles.stream().anyMatch(f -> "index.html".equals(f.path()));
        if (!hasIndex) {
            throw new BusinessException(ErrorCode.DEPLOY_NOT_READY, "构建产物不存在，不能部署");
        }
        for (BuildAgentClient.DistFile file : distFiles) {
            Path target = tmpDir.resolve(file.path()).normalize();
            if (!target.startsWith(tmpDir)) {
                throw new BusinessException(ErrorCode.DEPLOY_ERROR, "部署产物路径非法: " + file.path());
            }
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.write(target, file.content());
        }
    }

    /** 删除部署目录（下线/删除联动调用，失败静默）；deployKey 非法时直接忽略 */
    public void removeDeploy(String deployKey) {
        try {
            AppCodeFileUtils.cleanupQuietly(deployDir(deployKey));
        } catch (BusinessException e) {
            log.warn("删除部署目录失败，deployKey 非法: {}", deployKey);
        }
    }

    /** 部署目录是否已有可访问入口（index.html 存在） */
    public boolean hasDeployedFiles(String deployKey) {
        if (deployKey == null || !DEPLOY_KEY_PATTERN.matcher(deployKey).matches()) {
            return false;
        }
        return Files.isRegularFile(deployRoot.resolve(deployKey).resolve("index.html"));
    }

    /**
     * 失败回滚：清理临时目录；若旧目录已移走，则清掉新目录并把备份还原回 deploy/{deployKey}。
     */
    private void rollback(Path tmpDir, Path finalDir, Path bakDir, boolean movedOld) {
        AppCodeFileUtils.cleanupQuietly(tmpDir);
        if (movedOld && bakDir != null) {
            if (Files.exists(finalDir)) {
                AppCodeFileUtils.cleanupQuietly(finalDir);
            }
            if (Files.exists(bakDir)) {
                try {
                    AppCodeFileUtils.moveDir(bakDir, finalDir);
                } catch (IOException e) {
                    log.warn("部署回滚失败，备份目录保留在 {}", bakDir);
                }
            }
        }
    }

    /** 部署目录：deploy/{deployKey}/，key 白名单校验 + normalize 防穿越 */
    private Path deployDir(String deployKey) {
        if (deployKey == null || !DEPLOY_KEY_PATTERN.matcher(deployKey).matches()) {
            throw new BusinessException(ErrorCode.DEPLOY_ERROR, "非法部署标识");
        }
        Path dir = deployRoot.resolve(deployKey).normalize();
        if (!dir.startsWith(deployRoot)) {
            throw new BusinessException(ErrorCode.DEPLOY_ERROR, "非法部署路径");
        }
        return dir;
    }
}
