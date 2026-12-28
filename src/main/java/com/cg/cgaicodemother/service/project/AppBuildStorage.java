package com.cg.cgaicodemother.service.project;

import cn.hutool.core.util.IdUtil;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.utils.AppCodeFileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 工程项目构建产物存储层（方案 18 4.4 / 4.5）：{@code build/{appId}/} 目录管理。
 *
 * <pre>
 *   {app.upload.dir}/build/{appId}/build.log   构建日志（≤2MB，超出保留尾部并写截断标记）
 *   {app.upload.dir}/build/{appId}/dist/       当前构建产物（原子替换，旧产物不存在才成功）
 *   {app.upload.dir}/tmp/build-dist_{appId}_{snowflake}/  产物临时写入目录（与 dist 同盘）
 * </pre>
 *
 * <p>路径安全：所有写入/读取路径均做归一化 + 前缀校验 + 隐藏项/符号链接拒绝（与源码规则一致）。
 */
@Component
public class AppBuildStorage {

    private static final Logger log = LoggerFactory.getLogger(AppBuildStorage.class);

    /** 日志截断后保留的尾部预算下限（字节） */
    private static final long MIN_LOG_TAIL_BYTES = 1024L;
    /** 截断标记 */
    private static final String TRUNCATE_MARKER = "[日志过长，已截断较早内容]\n";
    /** dist 相对路径最大长度 */
    private static final int MAX_DIST_PATH_LENGTH = 300;

    private final Path buildRoot;
    private final Path tempRoot;
    private final long maxLogBytes;
    private final int maxArtifactFiles;
    private final long maxArtifactBytes;

    public AppBuildStorage(@Value("${app.upload.dir:./uploads}") String uploadDir,
                           @Value("${build.max-log-bytes:2097152}") long maxLogBytes,
                           @Value("${build.max-artifact-files:200}") int maxArtifactFiles,
                           @Value("${build.max-artifact-bytes:31457280}") long maxArtifactBytes) {
        Path uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
        this.buildRoot = uploadRoot.resolve("build");
        this.tempRoot = uploadRoot.resolve("tmp");
        this.maxLogBytes = maxLogBytes;
        this.maxArtifactFiles = maxArtifactFiles;
        this.maxArtifactBytes = maxArtifactBytes;
        try {
            Files.createDirectories(this.buildRoot);
            Files.createDirectories(this.tempRoot);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "创建构建存储目录失败: " + e.getMessage());
        }
    }

    /** 应用构建目录：build/{appId}/ */
    public Path buildDir(Long appId) {
        if (appId == null || appId <= 0) {
            throw new IllegalArgumentException("非法应用 id");
        }
        Path dir = buildRoot.resolve(String.valueOf(appId)).normalize();
        if (!dir.startsWith(buildRoot)) {
            throw new IllegalArgumentException("非法构建目录路径");
        }
        return dir;
    }

    /** 构建产物目录：build/{appId}/dist/ */
    public Path distDir(Long appId) {
        return buildDir(appId).resolve("dist");
    }

    /** 构建日志文件：build/{appId}/build.log */
    public Path logFile(Long appId) {
        return buildDir(appId).resolve("build.log");
    }

    /**
     * 构建开始前重置：清空旧 dist（BUILDING 期间预览/部署不可用），重写日志头。
     */
    public void resetForBuild(Long appId, String jobId) {
        Path dir = buildDir(appId);
        AppCodeFileUtils.cleanupQuietly(dir.resolve("dist"));
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "创建构建目录失败: " + e.getMessage());
        }
        String header = "[build] 开始构建，appId=" + appId + "，jobId=" + jobId
                + "，时间=" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) + "\n";
        try {
            Files.writeString(logFile(appId), header, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException e) {
            log.warn("写入构建日志头失败 appId={}: {}", appId, e.getMessage());
        }
    }

    /**
     * 追加构建日志（同步保证同一应用串行写入）；超过大小上限时保留尾部并写截断标记。
     */
    public synchronized void appendLog(Long appId, String line) {
        if (line == null || line.isEmpty()) {
            return;
        }
        String text = line.endsWith("\n") ? line : line + "\n";
        byte[] add = text.getBytes(StandardCharsets.UTF_8);
        Path logPath = logFile(appId);
        try {
            Files.createDirectories(logPath.getParent());
            long size = Files.exists(logPath) ? Files.size(logPath) : 0L;
            if (size + add.length <= maxLogBytes) {
                Files.write(logPath, add, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                return;
            }
            // 超限：读旧日志保留尾部，重写为「截断标记 + 尾部 + 新行」
            byte[] existing = Files.exists(logPath) ? Files.readAllBytes(logPath) : new byte[0];
            byte[] marker = TRUNCATE_MARKER.getBytes(StandardCharsets.UTF_8);
            long budget = Math.max(MIN_LOG_TAIL_BYTES, maxLogBytes - marker.length);
            long tailBudget = Math.max(0L, budget - add.length);
            int tailLen = (int) Math.min(existing.length, tailBudget);
            byte[] tail = new byte[tailLen];
            if (tailLen > 0) {
                System.arraycopy(existing, existing.length - tailLen, tail, 0, tailLen);
            }
            try (OutputStream out = Files.newOutputStream(logPath,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                out.write(marker);
                out.write(tail);
                out.write(add);
            }
        } catch (IOException e) {
            log.warn("写构建日志失败 appId={}: {}", appId, e.getMessage());
        }
    }

    /** 读取完整构建日志（不存在返回空串） */
    public String readLog(Long appId) {
        Path logPath = logFile(appId);
        if (!Files.isRegularFile(logPath)) {
            return "";
        }
        try {
            return Files.readString(logPath, StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.warn("读取构建日志失败 appId={}: {}", appId, e.getMessage());
            return "";
        }
    }

    /** 写入 dist 产物：临时目录 → 原子替换（旧 dist 不存在直接移动；存在则移 bak 后替换）；失败回滚 */
    public void writeDist(Long appId, List<BuildAgentClient.DistFile> files) {
        if (files == null || files.isEmpty()) {
            throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR, "构建产物为空");
        }
        if (files.size() > maxArtifactFiles) {
            throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR, "构建产物文件数超过上限 " + maxArtifactFiles);
        }
        List<BuildAgentClient.DistFile> normalized = new ArrayList<>(files.size());
        Set<String> seen = new HashSet<>();
        long total = 0L;
        for (BuildAgentClient.DistFile file : files) {
            String rel;
            try {
                rel = safeDistPath(file.path());
            } catch (IllegalArgumentException e) {
                throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR, "构建产物路径非法：" + e.getMessage());
            }
            if (!seen.add(rel)) {
                throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR, "构建产物存在重复文件：" + rel);
            }
            byte[] content = file.content() == null ? new byte[0] : file.content();
            total += content.length;
            if (total > maxArtifactBytes) {
                throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR, "构建产物总大小超过上限");
            }
            normalized.add(new BuildAgentClient.DistFile(rel, content));
        }

        Path finalDir = distDir(appId);
        Path tmpDir = null;
        Path bakDir = null;
        boolean movedOld = false;
        try {
            tmpDir = createTempDistDir(appId);
            for (BuildAgentClient.DistFile file : normalized) {
                Path target = tmpDir.resolve(file.path()).normalize();
                if (!target.startsWith(tmpDir)) {
                    throw new BusinessException(ErrorCode.BUILD_SERVICE_ERROR, "构建产物路径越界：" + file.path());
                }
                if (target.getParent() != null) {
                    Files.createDirectories(target.getParent());
                }
                Files.write(target, file.content());
            }
            Files.createDirectories(finalDir.getParent());
            if (Files.exists(finalDir)) {
                bakDir = finalDir.resolveSibling("dist.bak-" + IdUtil.getSnowflakeNextIdStr());
                AppCodeFileUtils.moveDir(finalDir, bakDir);
                movedOld = true;
            }
            AppCodeFileUtils.moveDir(tmpDir, finalDir);
            tmpDir = null;
            if (movedOld && bakDir != null) {
                try {
                    AppCodeFileUtils.deleteRecursively(bakDir);
                } catch (IOException e) {
                    log.warn("清理旧构建产物备份失败 appId={}: {}", appId, e.getMessage());
                }
            }
        } catch (BusinessException e) {
            rollback(tmpDir, finalDir, bakDir, movedOld);
            throw e;
        } catch (IOException e) {
            rollback(tmpDir, finalDir, bakDir, movedOld);
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "构建产物保存失败: " + e.getMessage());
        }
    }

    /**
     * 解析 dist 内文件的安全路径（不保证存在）：归一化 + 拒绝隐藏/穿越/符号链接。
     *
     * @throws IllegalArgumentException 路径非法
     */
    public Path resolveDistFile(Long appId, String rawPath) {
        String rel = safeDistPath(rawPath);
        Path base = distDir(appId);
        Path resolved = base.resolve(rel).normalize();
        if (!resolved.startsWith(base)) {
            throw new IllegalArgumentException("路径越界：" + rawPath);
        }
        Path cur = base;
        for (String part : rel.split("/")) {
            cur = cur.resolve(part);
            if (Files.isSymbolicLink(cur)) {
                throw new IllegalArgumentException("禁止通过符号链接访问：" + rawPath);
            }
        }
        return resolved;
    }

    /** dist 是否已包含入口 index.html */
    public boolean hasDistIndex(Long appId) {
        return Files.isRegularFile(distDir(appId).resolve("index.html"));
    }

    /**
     * 读取全部构建产物（部署用）：普通文件、拒绝符号链接/隐藏项，校验数量与总大小上限。
     */
    public List<BuildAgentClient.DistFile> readDistFiles(Long appId) {
        Path dist = distDir(appId);
        if (!Files.isDirectory(dist)) {
            throw new BusinessException(ErrorCode.DEPLOY_NOT_READY, "构建产物不存在，不能部署");
        }
        List<BuildAgentClient.DistFile> result = new ArrayList<>();
        long total = 0L;
        try (Stream<Path> stream = Files.walk(dist)) {
            List<Path> paths = stream.sorted(Comparator.comparing(p -> dist.relativize(p).toString())).toList();
            for (Path path : paths) {
                if (Files.isSymbolicLink(path) || !Files.isRegularFile(path)) {
                    continue;
                }
                String rel = dist.relativize(path).toString().replace('\\', '/');
                Path cur = dist;
                boolean hidden = false;
                for (String part : rel.split("/")) {
                    cur = cur.resolve(part);
                    if (part.startsWith(".") || Files.isSymbolicLink(cur)) {
                        hidden = true;
                        break;
                    }
                }
                if (hidden) {
                    continue;
                }
                byte[] bytes = Files.readAllBytes(path);
                if (result.size() + 1 > maxArtifactFiles) {
                    throw new BusinessException(ErrorCode.DEPLOY_ERROR, "构建产物文件数超过上限 " + maxArtifactFiles);
                }
                total += bytes.length;
                if (total > maxArtifactBytes) {
                    throw new BusinessException(ErrorCode.DEPLOY_ERROR, "构建产物总大小超过上限");
                }
                result.add(new BuildAgentClient.DistFile(rel, bytes));
            }
        } catch (BusinessException e) {
            throw e;
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.DEPLOY_ERROR, "读取构建产物失败: " + e.getMessage());
        }
        return result;
    }

    /** 清空 dist 与日志（保存新代码时调用：随后状态置 NOT_BUILT 并自动重建） */
    public void clearDistAndLog(Long appId) {
        AppCodeFileUtils.cleanupQuietly(buildDir(appId));
    }

    /** 删除应用构建目录（删除联动，失败静默） */
    public void delete(Long appId) {
        try {
            AppCodeFileUtils.cleanupQuietly(buildDir(appId));
        } catch (Exception e) {
            log.warn("清理应用构建目录失败 appId={}: {}", appId, e.getMessage());
        }
    }

    // ==================== 内部方法 ====================

    /**
     * 归一化并校验 dist 相对路径：拒绝绝对路径、盘符、隐藏项、`.`/`..` 段、超长。
     */
    public static String safeDistPath(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("文件路径不能为空");
        }
        String s = raw.trim().replace('\\', '/');
        if (s.startsWith("/") || s.contains(":") || s.contains("\0")) {
            throw new IllegalArgumentException("非法文件路径：" + raw);
        }
        String[] parts = s.split("/");
        List<String> clean = new ArrayList<>(parts.length);
        for (String part : parts) {
            if (part.isEmpty() || ".".equals(part) || "..".equals(part)) {
                throw new IllegalArgumentException("非法文件路径：" + raw);
            }
            if (part.startsWith(".")) {
                throw new IllegalArgumentException("禁止访问隐藏文件：" + part);
            }
            clean.add(part);
        }
        String rel = String.join("/", clean);
        if (rel.length() > MAX_DIST_PATH_LENGTH) {
            throw new IllegalArgumentException("文件路径过长：" + raw);
        }
        return rel;
    }

    private Path createTempDistDir(Long appId) throws IOException {
        Files.createDirectories(tempRoot);
        Path dir;
        do {
            String name = "build-dist_" + appId + "_" + IdUtil.getSnowflakeNextIdStr();
            dir = tempRoot.resolve(name).normalize();
        } while (!dir.startsWith(tempRoot) || Files.exists(dir));
        return Files.createDirectory(dir);
    }

    private void rollback(Path tmpDir, Path finalDir, Path bakDir, boolean movedOld) {
        if (tmpDir != null) {
            AppCodeFileUtils.cleanupQuietly(tmpDir);
        }
        if (movedOld && bakDir != null) {
            if (Files.exists(finalDir)) {
                AppCodeFileUtils.cleanupQuietly(finalDir);
            }
            if (Files.exists(bakDir)) {
                try {
                    AppCodeFileUtils.moveDir(bakDir, finalDir);
                } catch (IOException e) {
                    log.warn("构建产物回滚失败，备份目录保留在 {}", bakDir);
                }
            }
        }
    }
}
