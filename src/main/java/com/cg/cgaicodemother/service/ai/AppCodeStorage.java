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
 * 应用代码存储层（方案 08 第四章）：新目录规则 {@code codeGenType_appId}。
 *
 * <p>与旧 {@link CodeStorage} 的区别：正式目录不含 userId，仅由 appId 定位——
 * 因为 appId 全局唯一，目录位置可由「appId 查表得 codeGenType」推导出，无需入库；
 * 归属校验靠查 app 表的 userId，不靠目录。
 * <pre>
 *   {app.upload.dir}/tmp/{bizType}_{snowflakeId}/        临时生成目录（不变）
 *   {app.upload.dir}/app-code/{codeGenType}_{appId}/     正式目录（如 single_1）
 * </pre>
 *
 * <p>不新增静态映射，所有读取走鉴权接口，杜绝越权读取源码。
 */
@Component
public class AppCodeStorage {

    private static final Logger log = LoggerFactory.getLogger(AppCodeStorage.class);

    /** 所有生成类型允许的文件名并集（读取时按白名单过滤） */
    private static final Set<String> ALLOWED_PATHS = Arrays.stream(AppGenerationTypeEnum.values())
            .flatMap(type -> type.getFilePaths().stream())
            .collect(Collectors.toUnmodifiableSet());

    /** 临时目录最大保留时长，启动时清理超期残留 */
    private static final Duration TEMP_DIR_TTL = Duration.ofHours(24);

    private final Path appCodeRoot;
    private final Path tempRoot;
    private final ObjectMapper objectMapper;

    public AppCodeStorage(@Value("${app.upload.dir:./uploads}") String uploadDir,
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
        int cleaned = AppCodeFileUtils.cleanupExpiredTempDirs(this.tempRoot, TEMP_DIR_TTL);
        if (cleaned > 0) {
            log.info("已清理 {} 个过期的应用代码临时目录", cleaned);
        }
    }

    /**
     * 首次落盘：临时目录 → 原子移动到正式目录 {@code app-code/{codeGenType}_{appId}/}。
     *
     * @return fileManifest JSON 字符串
     */
    public String save(String codeGenType, Long appId, GeneratedCode code) {
        AppGenerationTypeEnum type = AppGenerationTypeEnum.fromCode(code.mode());
        rejectProject(type);
        Path finalDir = appDir(codeGenType, appId);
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
     * 覆盖式改写：新代码写临时目录 → 原目录移 bak → 新目录改名 → 删 bak。
     * 任一步失败都尝试回滚，保证原代码不变。
     */
    public String overwrite(String codeGenType, Long appId, GeneratedCode code) {
        AppGenerationTypeEnum type = AppGenerationTypeEnum.fromCode(code.mode());
        rejectProject(type);
        Path finalDir = appDir(codeGenType, appId);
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

    /** 读取应用源码文件（受控接口调用），按模式白名单过滤 */
    public List<AppFile> readFiles(String codeGenType, Long appId) {
        Path dir = appDir(codeGenType, appId);
        if (!Files.isDirectory(dir)) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "应用代码不存在");
        }
        AppGenerationTypeEnum type = AppGenerationTypeEnum.of(codeGenType);
        rejectProject(type);
        Set<String> allowed = type == null ? ALLOWED_PATHS : type.getFilePathSet();
        List<AppFile> result = new ArrayList<>();
        for (String path : type == null ? ALLOWED_PATHS : type.getFilePaths()) {
            Path file = AppCodeFileUtils.safeResolve(dir, path, allowed);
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

    /** 是否已有代码（兜底判断首次/继续）：index.html 存在即为已生成 */
    public boolean hasCode(String codeGenType, Long appId) {
        Path dir = appDir(codeGenType, appId);
        return Files.isRegularFile(dir.resolve("index.html"));
    }

    /** 内联成单文件 HTML：把 style.css 塞进 <style>、script.js 塞进 <script> */
    public String buildInlineHtml(String codeGenType, Long appId) {
        List<AppFile> files = readFiles(codeGenType, appId);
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
            html = html.replaceAll("(?is)<link[^>]*style\\.css[^>]*>", "");
            if (html.contains("</head>")) {
                html = html.replace("</head>", "<style>\n" + css + "\n</style>\n</head>");
            } else {
                html = "<style>\n" + css + "\n</style>\n" + html;
            }
        }
        if (!js.isEmpty()) {
            html = html.replaceAll("(?is)<script\\b[^>]*\\bsrc\\s*=\\s*[\"']script\\.js[\"'][^>]*>\\s*</script>", "");
            if (html.contains("</body>")) {
                html = html.replace("</body>", "<script>\n" + js + "\n</script>\n</body>");
            } else {
                html = html + "\n<script>\n" + js + "\n</script>";
            }
        }
        return html;
    }

    /** 删除应用代码目录（逻辑删除时调用，物理删除目录，失败静默） */
    public void delete(String codeGenType, Long appId) {
        AppCodeFileUtils.cleanupQuietly(appDir(codeGenType, appId));
    }

    /**
     * 拼当前代码为 JSON 字符串，作为 modify 的上下文。
     * 格式：{"mode":"single","files":[{"path":"index.html","content":"..."}]}
     */
    public String readCodeJson(String codeGenType, Long appId) {
        List<AppFile> files = readFiles(codeGenType, appId);
        StringBuilder sb = new StringBuilder();
        sb.append("{\"mode\":\"").append(escapeJson(codeGenType)).append("\",\"files\":[");
        for (int i = 0; i < files.size(); i++) {
            if (i > 0) {
                sb.append(",");
            }
            AppFile f = files.get(i);
            sb.append("{\"path\":\"").append(escapeJson(f.path())).append("\",\"content\":\"")
                    .append(escapeJson(f.content())).append("\"}");
        }
        sb.append("]}");
        return sb.toString();
    }

    /** 工程项目（vue）不走旧固定文件名白名单链路（方案 18 3.7.2） */
    private static void rejectProject(AppGenerationTypeEnum type) {
        if (type != null && type.isProject()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "工程项目使用专用工程存储链路");
        }
    }

    /** 源码文件对 */
    public record AppFile(String path, String content) {
    }

    /** 正式目录：app-code/{codeGenType}_{appId}/，normalize + 防穿越校验 */
    private Path appDir(String codeGenType, Long appId) {
        String safeType = codeGenType == null || codeGenType.isBlank() ? "single" : codeGenType;
        Path dir = appCodeRoot.resolve(safeType + "_" + appId).normalize();
        if (!dir.startsWith(appCodeRoot)) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "非法应用代码路径");
        }
        return dir;
    }

    private String manifestJson(GeneratedCode code) {
        List<String> paths = code.files().stream().map(GeneratedFile::path).toList();
        try {
            return objectMapper.writeValueAsString(paths.stream().map(p -> java.util.Map.of("path", p)).toList());
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "生成文件清单失败");
        }
    }

    private static String escapeJson(String s) {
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
