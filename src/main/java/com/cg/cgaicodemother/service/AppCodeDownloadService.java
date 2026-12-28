package com.cg.cgaicodemother.service;

import com.cg.cgaicodemother.entity.App;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 应用源码打包下载（需求：下载代码到本地二次开发）。
 *
 * <p>打包对象是「应用原始生成目录」{@code app-code/{codeGenType}_{appId}/}，而不是构建产物
 * （{@code build/{appId}/dist}）或部署目录（{@code deploy/{deployKey}}），保证下载到的是可继续开发的源码。
 *
 * <p>过滤规则：跳过 {@code node_modules} / {@code dist} / {@code build} 目录（体积大且可重新安装/生成）、
 * 任意以 {@code .} 开头的隐藏文件或目录（覆盖 {@code .DS_Store}、{@code .env}、{@code .git} 等系统或敏感配置）
 * 以及符号链接；同时限制文件数与解压前总大小，防止异常工程打爆内存。
 */
@Component
public class AppCodeDownloadService {

    private static final Logger log = LoggerFactory.getLogger(AppCodeDownloadService.class);

    /** 打包时跳过的目录（均为可重新安装/构建生成的目录） */
    private static final Set<String> EXCLUDED_DIRS = Set.of("node_modules", "dist", "build");

    /** 解压前文件数上限 */
    private static final int MAX_FILES = 2000;
    /** 解压前源码总大小上限（20MB） */
    private static final long MAX_TOTAL_BYTES = 20L * 1024 * 1024;

    private final Path appCodeRoot;

    public AppCodeDownloadService(@Value("${app.upload.dir:./uploads}") String uploadDir) {
        this.appCodeRoot = Paths.get(uploadDir).toAbsolutePath().normalize().resolve("app-code");
    }

    /**
     * 将应用原始源码目录（按过滤规则）打包为 ZIP。
     *
     * @param app 应用（需已有 id / codeGenType / appName）
     * @return ZIP 文件名与字节内容
     */
    public DownloadFile zip(App app) {
        AppGenerationTypeEnum type = AppGenerationTypeEnum.fromCode(app.getCodeGenType());
        Path sourceDir = resolveSourceDir(type, app.getId());
        if (!Files.isDirectory(sourceDir)) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "应用还没有可下载的源码");
        }
        List<Path> files = collectFiles(sourceDir);
        if (files.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "应用还没有可下载的源码");
        }
        String baseName = safeBaseName(app.getAppName(), app.getId());
        byte[] bytes = buildZip(sourceDir, files, baseName);
        log.info("应用源码打包完成 appId={}, files={}, zipBytes={}", app.getId(), files.size(), bytes.length);
        return new DownloadFile(baseName + ".zip", bytes);
    }

    /** 应用原始生成目录：app-code/{codeGenType}_{appId}/ */
    private Path resolveSourceDir(AppGenerationTypeEnum type, Long appId) {
        Path dir = appCodeRoot.resolve(type.getCode() + "_" + appId).normalize();
        if (!dir.startsWith(appCodeRoot)) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "非法工程源码路径");
        }
        return dir;
    }

    /** 按过滤规则收集待打包文件（相对路径升序，保证 ZIP 内容稳定） */
    private List<Path> collectFiles(Path sourceDir) {
        List<Path> files = new ArrayList<>();
        long[] totalBytes = {0L};
        try {
            Files.walkFileTree(sourceDir, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (dir.equals(sourceDir)) {
                        return FileVisitResult.CONTINUE;
                    }
                    String name = dir.getFileName().toString();
                    if (isExcludedName(name) || EXCLUDED_DIRS.contains(name)) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (!attrs.isRegularFile() || attrs.isSymbolicLink()) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (isExcludedName(file.getFileName().toString())) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (files.size() >= MAX_FILES) {
                        throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "工程文件数量过多，无法打包下载");
                    }
                    totalBytes[0] += attrs.size();
                    if (totalBytes[0] > MAX_TOTAL_BYTES) {
                        throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "工程源码体积过大，无法打包下载");
                    }
                    files.add(file);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (BusinessException e) {
            throw e;
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "读取工程源码失败: " + e.getMessage());
        }
        files.sort((a, b) -> relativeUnix(sourceDir, a).compareTo(relativeUnix(sourceDir, b)));
        return files;
    }

    /** 隐藏项（.DS_Store / .env / .git 等）与显式排除项一律不打包 */
    static boolean isExcludedName(String name) {
        return name == null || name.isBlank() || name.startsWith(".") || EXCLUDED_DIRS.contains(name);
    }

    private byte[] buildZip(Path sourceDir, List<Path> files, String rootFolder) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            for (Path file : files) {
                String rel = relativeUnix(sourceDir, file);
                ZipEntry entry = new ZipEntry(rootFolder + "/" + rel);
                entry.setTime(Files.getLastModifiedTime(file).toMillis());
                zos.putNextEntry(entry);
                Files.copy(file, zos);
                zos.closeEntry();
            }
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.CODE_STORAGE_ERROR, "打包工程源码失败: " + e.getMessage());
        }
        return out.toByteArray();
    }

    private static String relativeUnix(Path base, Path file) {
        return base.relativize(file).toString().replace('\\', '/');
    }

    /**
     * ZIP 内顶层文件夹与下载文件名：使用应用名称，剔除 Windows/Unix 文件名非法字符与控制字符；
     * 为空时回退 {@code app-{appId}}，最长 60 字符。
     */
    static String safeBaseName(String appName, Long appId) {
        String name = appName == null ? "" : appName;
        name = name.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_");
        name = name.replaceAll("^[.\\s]+|[.\\s]+$", "");
        if (name.isBlank()) {
            name = "app-" + appId;
        }
        if (name.length() > 60) {
            name = name.substring(0, 60).trim();
        }
        return name;
    }

    /** 下载文件：文件名（含 .zip）与 ZIP 字节 */
    public record DownloadFile(String filename, byte[] content) {
    }
}
