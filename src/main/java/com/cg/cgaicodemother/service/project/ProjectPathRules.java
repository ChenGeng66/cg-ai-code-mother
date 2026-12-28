package com.cg.cgaicodemother.service.project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 工程项目文件路径规则（方案 18 3.4 / 3.7.1）：路径归一化与安全校验、扩展名白名单、跳过规则、源码遍历。
 *
 * <p>所有非法输入统一抛 {@link IllegalArgumentException}（消息为可读中文），由工具转为给模型的失败文本、
 * 由校验器聚合为校验错误。
 */
public final class ProjectPathRules {

    /** 允许的源码扩展名（小写，不含点） */
    public static final Set<String> ALLOWED_EXTENSIONS =
            Set.of("vue", "js", "css", "html", "json", "svg", "txt", "md");

    /** 禁止进入/列出的目录名 */
    public static final Set<String> EXCLUDED_DIRS = Set.of("node_modules", "dist");

    private ProjectPathRules() {
    }

    /**
     * 归一化并校验相对路径：反斜杠转 `/`，拒绝空路径、绝对路径、盘符、`.`/`..` 段、隐藏项、排除目录。
     *
     * @param raw 模型/调用方传入的相对路径
     * @return 归一化后的相对路径（以 `/` 分隔）
     */
    public static String normalizeRelative(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("文件路径不能为空");
        }
        String s = raw.trim().replace('\\', '/');
        if (s.startsWith("/") || s.contains(":") || s.matches("^[A-Za-z]:.*")) {
            throw new IllegalArgumentException("路径必须是工作目录内的相对路径：" + raw);
        }
        String[] parts = s.split("/");
        List<String> clean = new ArrayList<>(parts.length);
        for (String part : parts) {
            if (part.isEmpty() || ".".equals(part) || "..".equals(part)) {
                throw new IllegalArgumentException("非法路径：" + raw);
            }
            if (part.startsWith(".")) {
                throw new IllegalArgumentException("禁止访问隐藏文件或目录：" + part);
            }
            if (EXCLUDED_DIRS.contains(part)) {
                throw new IllegalArgumentException("禁止访问 " + part + " 目录：" + raw);
            }
            clean.add(part);
        }
        return String.join("/", clean);
    }

    /**
     * 解析到基准目录内的安全路径：归一化 + normalize + 前缀校验 + 逐级符号链接拒绝。
     *
     * @param base 工作目录（绝对、已归一化）
     * @param raw  相对路径
     */
    public static Path resolveInside(Path base, String raw) {
        String rel = normalizeRelative(raw);
        Path resolved = base.resolve(rel).normalize();
        if (!resolved.startsWith(base)) {
            throw new IllegalArgumentException("路径越界：" + raw);
        }
        // 逐级检查符号链接，防止借符号链接逃出工作目录
        Path cur = base;
        for (String part : rel.split("/")) {
            cur = cur.resolve(part);
            if (Files.isSymbolicLink(cur)) {
                throw new IllegalArgumentException("禁止通过符号链接访问：" + raw);
            }
        }
        return resolved;
    }

    /** 扩展名是否在白名单内（大小写不敏感） */
    public static boolean hasAllowedExtension(String path) {
        String ext = extension(path);
        return ext != null && ALLOWED_EXTENSIONS.contains(ext);
    }

    /** 取扩展名（小写，不含点）；无扩展名返回 null */
    public static String extension(String path) {
        if (path == null) {
            return null;
        }
        String name = path;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return null;
        }
        return name.substring(dot + 1).toLowerCase();
    }

    /** 相对基准目录的 `/` 分隔路径 */
    public static String relativeUnix(Path base, Path file) {
        return base.relativize(file).toString().replace('\\', '/');
    }

    /** 路径是否应跳过：任一段为隐藏项或 node_modules / dist */
    public static boolean shouldSkip(Path base, Path file) {
        Path rel = base.relativize(file);
        for (Path seg : rel) {
            String name = seg.toString();
            if (name.startsWith(".") || EXCLUDED_DIRS.contains(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 遍历工作目录内全部源码文件（普通文件、跳过隐藏项/node_modules/dist/符号链接），按相对路径排序。
     * 目录不存在时返回空列表。
     */
    public static List<Path> walkSourceFiles(Path base) throws IOException {
        if (base == null || !Files.isDirectory(base)) {
            return List.of();
        }
        List<Path> result = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(base)) {
            stream.forEach(p -> {
                if (Files.isSymbolicLink(p)) {
                    return;
                }
                if (!Files.isRegularFile(p)) {
                    return;
                }
                if (shouldSkip(base, p)) {
                    return;
                }
                result.add(p);
            });
        }
        result.sort(Comparator.comparing(p -> relativeUnix(base, p)));
        return result;
    }
}
