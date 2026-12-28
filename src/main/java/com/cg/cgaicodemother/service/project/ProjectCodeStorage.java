package com.cg.cgaicodemother.service.project;

import cn.hutool.core.util.IdUtil;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.service.project.ProjectPathRules;
import com.cg.cgaicodemother.utils.AppCodeFileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * 工程项目源码存储层（方案 18 3.7.2）：模板种子、临时工作目录、原子保存/覆盖、递归读取与删除。
 *
 * <pre>
 *   {app.upload.dir}/templates 打包在 classpath: templates/vue-project/**
 *   {app.upload.dir}/tmp/vue-project_{snowflakeId}/      生成临时工作目录（工具只允许写这里）
 *   {app.upload.dir}/app-code/vue_{appId}/               正式目录（保存时由临时目录原子移动）
 * </pre>
 */
@Component
public class ProjectCodeStorage {

    private static final Logger log = LoggerFactory.getLogger(ProjectCodeStorage.class);

    /** 模板文件固定清单（不依赖 classpath 目录遍历，兼容 fat jar） */
    private static final List<String> TEMPLATE_FILES = List.of(
            "index.html",
            "package.json",
            "vite.config.js",
            "src/main.js",
            "src/App.vue",
            "src/router/index.js",
            "src/pages/Home.vue",
            "src/styles/base.css"
    );

    private static final String TEMPLATE_ROOT = "templates/vue-project/";

    /** 读取全部源码时的总量保护（与校验默认值一致 1.5MB） */
    private static final long MAX_READ_TOTAL_BYTES = 1572864L;

    private final Path appCodeRoot;
    private final Path tempRoot;

    public ProjectCodeStorage(@Value("${app.upload.dir:./uploads}") String uploadDir) {
        Path uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
        this.appCodeRoot = uploadRoot.resolve("app-code");
        this.tempRoot = uploadRoot.resolve("tmp");
        try {
            Files.createDirectories(this.appCodeRoot);
            Files.createDirectories(this.tempRoot);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "创建工程项目存储目录失败: " + e.getMessage());
        }
    }

    /**
     * 首次生成：创建临时工作目录并写入模板固定文件清单。
     *
     * @return 临时工作目录（绝对路径）
     */
    public Path createFromTemplate() {
        Path dir = createTempWorkDir();
        try {
            for (String path : TEMPLATE_FILES) {
                Path target = ProjectPathRules.resolveInside(dir, path);
                if (target.getParent() != null) {
                    Files.createDirectories(target.getParent());
                }
                Files.write(target, readTemplate(path));
            }
            return dir;
        } catch (Exception e) {
            AppCodeFileUtils.cleanupQuietly(dir);
            if (e instanceof BusinessException be) {
                throw be;
            }
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "写入工程模板失败: " + e.getMessage());
        }
    }

    /**
     * 继续修改：把正式目录 app-code/vue_{appId} 递归复制到临时工作目录（排除 node_modules/dist/隐藏项）。
     */
    public Path copyToTemp(Long appId) {
        Path source = appDir(appId);
        if (!Files.isDirectory(source)) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "工程源码不存在");
        }
        Path dir = createTempWorkDir();
        try {
            List<Path> files = ProjectPathRules.walkSourceFiles(source);
            for (Path file : files) {
                String rel = ProjectPathRules.relativeUnix(source, file);
                Path target = ProjectPathRules.resolveInside(dir, rel);
                if (target.getParent() != null) {
                    Files.createDirectories(target.getParent());
                }
                Files.copy(file, target);
            }
            return dir;
        } catch (Exception e) {
            AppCodeFileUtils.cleanupQuietly(dir);
            if (e instanceof BusinessException be) {
                throw be;
            }
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "复制工程源码失败: " + e.getMessage());
        }
    }

    /**
     * 首次落盘：临时工作目录 → app-code/vue_{appId}；目标已存在时按覆盖语义处理。
     */
    public void saveFromDir(Long appId, Path workDir) {
        Path finalDir = appDir(appId);
        if (Files.exists(finalDir)) {
            overwriteFromDir(appId, workDir);
            return;
        }
        try {
            Files.createDirectories(finalDir.getParent());
            AppCodeFileUtils.moveDir(workDir, finalDir);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "工程保存失败: " + e.getMessage());
        }
    }

    /**
     * 覆盖式落盘：原目录移 bak → 临时目录改名就位 → 删 bak；任一步失败回滚原目录。
     */
    public void overwriteFromDir(Long appId, Path workDir) {
        Path finalDir = appDir(appId);
        Path bakDir = finalDir.resolveSibling(finalDir.getFileName() + ".bak-" + IdUtil.getSnowflakeNextIdStr());
        boolean movedOld = false;
        try {
            Files.createDirectories(finalDir.getParent());
            if (Files.exists(finalDir)) {
                AppCodeFileUtils.moveDir(finalDir, bakDir);
                movedOld = true;
            }
            AppCodeFileUtils.moveDir(workDir, finalDir);
            if (movedOld) {
                AppCodeFileUtils.deleteRecursively(bakDir);
            }
        } catch (IOException e) {
            if (Files.exists(finalDir)) {
                AppCodeFileUtils.cleanupQuietly(finalDir);
            }
            if (movedOld && Files.exists(bakDir)) {
                try {
                    AppCodeFileUtils.moveDir(bakDir, finalDir);
                } catch (IOException rollbackError) {
                    log.warn("工程覆盖回滚失败，备份目录保留在 {}", bakDir);
                }
            }
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "工程覆盖保存失败: " + e.getMessage());
        }
    }

    /** 是否已有工程源码（首判断兜底）：index.html 存在即视为已生成 */
    public boolean hasCode(Long appId) {
        return Files.isRegularFile(appDir(appId).resolve("index.html"));
    }

    /** 读取全部源码文件（按路径排序，仅白名单扩展名，总量上限保护） */
    public List<ProjectFile> readAllFiles(Long appId) {
        Path dir = appDir(appId);
        if (!Files.isDirectory(dir)) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "工程源码不存在");
        }
        try {
            List<Path> files = ProjectPathRules.walkSourceFiles(dir);
            List<ProjectFile> result = new java.util.ArrayList<>();
            long total = 0;
            for (Path file : files) {
                String rel = ProjectPathRules.relativeUnix(dir, file);
                if (!ProjectPathRules.hasAllowedExtension(rel)) {
                    continue;
                }
                long size = Files.size(file);
                total += size;
                if (total > MAX_READ_TOTAL_BYTES) {
                    throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "工程源码总大小超过上限，无法读取");
                }
                result.add(new ProjectFile(rel, Files.readString(file, StandardCharsets.UTF_8)));
            }
            return result;
        } catch (BusinessException e) {
            throw e;
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "读取工程源码失败: " + e.getMessage());
        }
    }

    /** 读取单个源码文件（路径白名单 + 防穿越） */
    public String readFile(Long appId, String path) {
        Path dir = appDir(appId);
        if (!Files.isDirectory(dir)) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "工程源码不存在");
        }
        try {
            Path file = ProjectPathRules.resolveInside(dir, path);
            if (!Files.isRegularFile(file)) {
                throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "文件不存在: " + path);
            }
            if (Files.size(file) > 204800) {
                throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "文件过大，无法读取: " + path);
            }
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, e.getMessage());
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "读取工程源码失败: " + e.getMessage());
        }
    }

    /** 删除正式工程源码目录（删除应用联动，失败静默） */
    public void delete(Long appId) {
        AppCodeFileUtils.cleanupQuietly(appDir(appId));
    }

    /** 清理临时工作目录（落盘移动后为 no-op；失败时清理） */
    public void deleteTemp(Path workDir) {
        AppCodeFileUtils.cleanupQuietly(workDir);
    }

    /** 正式目录：app-code/vue_{appId}/ */
    public Path appDir(Long appId) {
        Path dir = appCodeRoot.resolve("vue_" + appId).normalize();
        if (!dir.startsWith(appCodeRoot)) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "非法工程源码路径");
        }
        return dir;
    }

    private Path createTempWorkDir() {
        try {
            Files.createDirectories(tempRoot);
            Path dir;
            do {
                String name = "vue-project_" + IdUtil.getSnowflakeNextIdStr();
                dir = tempRoot.resolve(name).normalize();
            } while (!dir.startsWith(tempRoot) || Files.exists(dir));
            return Files.createDirectory(dir);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "创建工程临时目录失败: " + e.getMessage());
        }
    }

    private byte[] readTemplate(String path) throws IOException {
        ClassPathResource resource = new ClassPathResource(TEMPLATE_ROOT + path);
        try (InputStream in = resource.getInputStream()) {
            return in.readAllBytes();
        }
    }

    /** 源码文件对 */
    public record ProjectFile(String path, String content) {
    }
}
