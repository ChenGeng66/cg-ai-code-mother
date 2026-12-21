package com.cg.cgaicodemother.utils;

import cn.hutool.core.util.IdUtil;
import com.cg.cgaicodemother.ai.dto.GeneratedFile;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 应用代码文件写入工具类：临时目录创建、源码写入、目录原子移动、递归删除与过期临时目录清理。
 *
 * <p>统一约束：
 * <ul>
 *     <li>文件名必须命中白名单，且 resolve 后仍在目标目录内（防路径穿越）；</li>
 *     <li>文件统一 UTF-8 写入；</li>
 *     <li>目录移动优先 ATOMIC_MOVE，不支持时降级普通移动；</li>
 *     <li>临时目录命名规则：{@code {bizType}_{snowflakeId}}，保证每次生成唯一。</li>
 * </ul>
 */
public final class AppCodeFileUtils {

    private AppCodeFileUtils() {
    }

    /**
     * 创建本次生成的临时目录，命名规则：{@code {bizType}_{snowflakeId}}。
     *
     * @param tempRoot 临时目录根（与正式目录位于同一磁盘根下，保证可原子移动）
     * @param type     生成类型枚举
     */
    public static Path createTempDir(Path tempRoot, AppGenerationTypeEnum type) throws IOException {
        Files.createDirectories(tempRoot);
        String dirName;
        Path dir;
        do {
            dirName = type.getCode() + "_" + IdUtil.getSnowflakeNextIdStr();
            dir = tempRoot.resolve(dirName).normalize();
        } while (!dir.startsWith(tempRoot) || Files.exists(dir));
        return Files.createDirectory(dir);
    }

    /**
     * 将生成结果写入指定目录。
     *
     * @param dir          目标目录
     * @param files        文件列表
     * @param allowedPaths 允许的文件名白名单
     */
    public static void writeFiles(Path dir, List<GeneratedFile> files, Set<String> allowedPaths) throws IOException {
        if (files == null || files.isEmpty()) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "待写入文件列表为空");
        }
        Files.createDirectories(dir);
        for (GeneratedFile file : files) {
            Path target = safeResolve(dir, file.path(), allowedPaths);
            Files.writeString(target, file.content(), StandardCharsets.UTF_8);
        }
    }

    /** 文件名白名单 + resolve 后必须仍在目标目录内，杜绝路径穿越 */
    public static Path safeResolve(Path dir, String path, Set<String> allowedPaths) {
        if (path == null || !allowedPaths.contains(path)) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "非法文件路径: " + path);
        }
        Path resolved = dir.resolve(path).normalize();
        if (!resolved.startsWith(dir)) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "路径越界: " + path);
        }
        return resolved;
    }

    /** 原子移动目录，不支持 ATOMIC_MOVE 时降级为普通移动 */
    public static void moveDir(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** 递归删除目录（不存在则忽略） */
    public static void deleteRecursively(Path dir) throws IOException {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(dir)) {
            stream.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // 单个文件删除失败不影响其余清理
                }
            });
        }
    }

    /** 静默清理目录（清理失败不影响主流程） */
    public static void cleanupQuietly(Path dir) {
        try {
            deleteRecursively(dir);
        } catch (IOException ignored) {
            // 清理失败不覆盖主异常
        }
    }

    /**
     * 清理超过指定时长的临时目录，防止进程异常退出后残留。
     *
     * @param tempRoot 临时目录根
     * @param maxAge   最大保留时长
     * @return 清理的目录数量
     */
    public static int cleanupExpiredTempDirs(Path tempRoot, Duration maxAge) {
        if (tempRoot == null || !Files.isDirectory(tempRoot)) {
            return 0;
        }
        Instant deadline = Instant.now().minus(maxAge);
        int cleaned = 0;
        try (Stream<Path> children = Files.list(tempRoot)) {
            for (Path child : children.toList()) {
                if (!Files.isDirectory(child)) {
                    continue;
                }
                try {
                    FileTime lastModified = Files.getLastModifiedTime(child);
                    if (lastModified.toInstant().isBefore(deadline)) {
                        deleteRecursively(child);
                        cleaned++;
                    }
                } catch (IOException ignored) {
                    // 单个目录清理失败跳过
                }
            }
        } catch (IOException ignored) {
            // 临时目录读取失败不影响启动
        }
        return cleaned;
    }
}
