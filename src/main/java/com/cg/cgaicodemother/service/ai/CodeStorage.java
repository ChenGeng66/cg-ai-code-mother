package com.cg.cgaicodemother.service.ai;

import cn.hutool.core.util.IdUtil;
import com.cg.cgaicodemother.ai.dto.GeneratedCode;
import com.cg.cgaicodemother.ai.dto.GeneratedFile;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.utils.AppCodeFileUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 代码存储层（方案 05 第七章）：正式目录落盘/覆盖原子性、读取、内联预览。
 *
 * <p>目录结构：
 * <pre>
 *   {app.upload.dir}/tmp/{bizType}_{snowflakeId}/               临时生成目录（成功后原子移动走）
 *   {app.upload.dir}/app-code/{userId}/{appId}/                 正式应用代码目录
 * </pre>
 *
 * <p>不新增静态映射，所有读取走鉴权接口，杜绝越权读取源码。
 */
@Component
public class CodeStorage {

    private static final Logger log = LoggerFactory.getLogger(CodeStorage.class);

    /** 所有生成类型允许的文件名并集（读取时按白名单过滤） */
    private static final Set<String> ALLOWED_PATHS = Arrays.stream(AppGenerationTypeEnum.values())
            .flatMap(type -> type.getFilePaths().stream())
            .collect(Collectors.toUnmodifiableSet());

    /** 临时目录最大保留时长，启动时清理超期残留 */
    private static final Duration TEMP_DIR_TTL = Duration.ofHours(24);

    private final Path appCodeRoot;
    private final Path tempRoot;
    private final ObjectMapper objectMapper;

    public CodeStorage(@Value("${app.upload.dir:./uploads}") String uploadDir,
                       ObjectMapper objectMapper) {
        Path uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
        this.appCodeRoot = uploadRoot.resolve("app-code");
        this.tempRoot = uploadRoot.resolve("tmp");
        this.objectMapper = objectMapper;
        try {
            Files.createDirectories(this.appCodeRoot);
            Files.createDirectories(this.tempRoot);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "创建应用代码存储目录失败: " + e.getMessage());
        }
        // 进程异常退出可能残留临时目录，启动时清理超过 24 小时的
        int cleaned = AppCodeFileUtils.cleanupExpiredTempDirs(this.tempRoot, TEMP_DIR_TTL);
        if (cleaned > 0) {
            log.info("已清理 {} 个过期的应用代码临时目录", cleaned);
        }
    }

    /**
     * 落盘生成代码（创建场景）：
     * 写入临时目录 {@code tmp/{bizType}_{snowflakeId}/} → 原子移动为正式目录 {@code app-code/{userId}/{appId}/}。
     *
     * @param userId 用户ID
     * @param appId  应用ID
     * @param code   生成结果
     * @return fileManifest JSON 字符串
     */
    public String save(Long userId, Long appId, GeneratedCode code) {
        AppGenerationTypeEnum type = AppGenerationTypeEnum.fromCode(code.mode());
        Path finalDir = appDir(userId, appId);
        Path tmpDir = null;
        try {
            tmpDir = AppCodeFileUtils.createTempDir(tempRoot, type);
            AppCodeFileUtils.writeFiles(tmpDir, code.files(), type.getFilePathSet());
            Files.createDirectories(finalDir.getParent());
            AppCodeFileUtils.moveDir(tmpDir, finalDir);
            return manifestJson(code);
        } catch (BusinessException e) {
            AppCodeFileUtils.cleanupQuietly(tmpDir);
            throw e;
        } catch (IOException e) {
            AppCodeFileUtils.cleanupQuietly(tmpDir);
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "代码落盘失败: " + e.getMessage());
        }
    }

    /**
     * 覆盖式改写代码（修改场景）：
     * 新代码写临时目录 → 原目录移 bak → 新目录改名为正式目录 → 删 bak。
     * 任一步失败都尝试回滚，保证原代码不变。
     */
    public String overwrite(Long userId, Long appId, GeneratedCode code) {
        AppGenerationTypeEnum type = AppGenerationTypeEnum.fromCode(code.mode());
        Path finalDir = appDir(userId, appId);
        Path bakDir = finalDir.resolveSibling(finalDir.getFileName() + ".bak-" + IdUtil.getSnowflakeNextIdStr());
        Path tmpDir = null;
        boolean movedOld = false;
        try {
            tmpDir = AppCodeFileUtils.createTempDir(tempRoot, type);
            AppCodeFileUtils.writeFiles(tmpDir, code.files(), type.getFilePathSet());
            if (Files.exists(finalDir)) {
                AppCodeFileUtils.moveDir(finalDir, bakDir);
                movedOld = true;
            }
            AppCodeFileUtils.moveDir(tmpDir, finalDir);
            if (movedOld) {
                AppCodeFileUtils.deleteRecursively(bakDir);
            }
            return manifestJson(code);
        } catch (BusinessException | IOException e) {
            AppCodeFileUtils.cleanupQuietly(tmpDir);
            // 回滚：新目录若已建立则删除，恢复原目录
            if (Files.exists(finalDir)) {
                AppCodeFileUtils.cleanupQuietly(finalDir);
            }
            if (movedOld && Files.exists(bakDir)) {
                try {
                    AppCodeFileUtils.moveDir(bakDir, finalDir);
                } catch (IOException ignored) {
                    // 回滚失败，原目录仍保留在 bak
                }
            }
            if (e instanceof BusinessException be) {
                throw be;
            }
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "代码覆盖失败: " + e.getMessage());
        }
    }

    /**
     * 读取应用源码文件（受控接口调用）。
     */
    public List<AppFile> readFiles(Long userId, Long appId) {
        Path dir = appDir(userId, appId);
        if (!Files.isDirectory(dir)) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "应用代码不存在");
        }
        List<AppFile> result = new ArrayList<>();
        for (String path : ALLOWED_PATHS) {
            Path file = AppCodeFileUtils.safeResolve(dir, path, ALLOWED_PATHS);
            if (Files.isRegularFile(file)) {
                try {
                    result.add(new AppFile(path, Files.readString(file, StandardCharsets.UTF_8)));
                } catch (IOException e) {
                    throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "读取代码失败: " + path);
                }
            }
        }
        return result;
    }

    /**
     * 内联成单文件 HTML：把 style.css 塞进 <style>、script.js 塞进 <script>。
     * 供 iframe srcdoc 渲染，无对外资源 URL，相对路径资源无法绕过鉴权。
     */
    public String buildInlineHtml(Long userId, Long appId) {
        List<AppFile> files = readFiles(userId, appId);
        String html = files.stream()
                .filter(f -> "index.html".equals(f.path()))
                .map(AppFile::content)
                .findFirst().orElse("");
        if (html.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "index.html 不存在");
        }
        String css = files.stream()
                .filter(f -> "style.css".equals(f.path()))
                .map(AppFile::content).findFirst().orElse("");
        String js = files.stream()
                .filter(f -> "script.js".equals(f.path()))
                .map(AppFile::content).findFirst().orElse("");

        if (!css.isEmpty()) {
            // 移除指向本地 style.css 的 <link>：srcdoc 内相对路径取不到，样式由下方内联提供
            html = html.replaceAll("(?is)<link[^>]*style\\.css[^>]*>", "");
            if (html.contains("</head>")) {
                html = html.replace("</head>", "<style>\n" + css + "\n</style>\n</head>");
            } else {
                html = "<style>\n" + css + "\n</style>\n" + html;
            }
        }
        if (!js.isEmpty()) {
            // 移除指向本地 script.js 的 <script src>：srcdoc 内相对路径取不到，脚本由下方内联提供
            html = html.replaceAll("(?is)<script\\b[^>]*\\bsrc\\s*=\\s*[\"']script\\.js[\"'][^>]*>\\s*</script>", "");
            if (html.contains("</body>")) {
                html = html.replace("</body>", "<script>\n" + js + "\n</script>\n</body>");
            } else {
                html = html + "\n<script>\n" + js + "\n</script>";
            }
        }
        return html;
    }

    /** 删除应用代码目录（逻辑删除时调用，物理删除目录） */
    public void delete(Long userId, Long appId) {
        AppCodeFileUtils.cleanupQuietly(appDir(userId, appId));
    }

    /** 源码文件对 */
    public record AppFile(String path, String content) {
    }

    private Path appDir(Long userId, Long appId) {
        return appCodeRoot.resolve(String.valueOf(userId)).resolve(String.valueOf(appId)).normalize();
    }

    private String manifestJson(GeneratedCode code) {
        List<String> paths = code.files().stream().map(GeneratedFile::path).toList();
        try {
            return objectMapper.writeValueAsString(paths.stream().map(p -> java.util.Map.of("path", p)).toList());
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "生成文件清单失败");
        }
    }
}
