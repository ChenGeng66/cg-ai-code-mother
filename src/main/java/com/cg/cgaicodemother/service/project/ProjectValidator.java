package com.cg.cgaicodemother.service.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 工程项目结构校验器（方案 18 3.7.1）：生成完成后、保存前执行。
 *
 * <p>原则：生成阶段校验"结构与约束"，"能不能跑"由构建阶段（vite build）兜底。
 * 其中 package.json 依赖集合与主版本为强校验，与 builder 镜像预装依赖一一对应。
 */
@Component
public class ProjectValidator {

    private static final List<String> REQUIRED_FILES = List.of(
            "index.html", "package.json", "vite.config.js", "src/main.js", "src/App.vue"
    );

    /** 依赖白名单：dependencies 必须恰为该集合 */
    private static final Map<String, Integer> REQUIRED_DEPENDENCIES = Map.of(
            "vue", 3,
            "vue-router", 4
    );

    /** 依赖白名单：devDependencies 必须恰为该集合 */
    private static final Map<String, Integer> REQUIRED_DEV_DEPENDENCIES = Map.of(
            "@vitejs/plugin-vue", 4,
            "vite", 4
    );

    private static final Pattern MAJOR_PATTERN = Pattern.compile("^[~^=v\\s]*([0-9]+)");

    private final ObjectMapper objectMapper;
    private final int maxFiles;
    private final long maxFileBytes;
    private final long maxTotalBytes;

    public ProjectValidator(ObjectMapper objectMapper,
                            @Value("${ai.project.max-files:30}") int maxFiles,
                            @Value("${ai.project.max-file-bytes:204800}") long maxFileBytes,
                            @Value("${ai.project.max-total-bytes:1572864}") long maxTotalBytes) {
        this.objectMapper = objectMapper;
        this.maxFiles = maxFiles;
        this.maxFileBytes = maxFileBytes;
        this.maxTotalBytes = maxTotalBytes;
    }

    /**
     * 校验工作目录：返回全部不通过原因（空列表即通过）。
     */
    public ValidationResult validate(Path workDir) {
        List<String> errors = new ArrayList<>();
        if (workDir == null || !Files.isDirectory(workDir)) {
            errors.add("工作目录不存在");
            return new ValidationResult(false, errors, 0);
        }

        // 1) 必要文件
        List<String> missing = new ArrayList<>();
        for (String required : REQUIRED_FILES) {
            if (!Files.isRegularFile(workDir.resolve(required))) {
                missing.add(required);
            }
        }
        if (!missing.isEmpty()) {
            errors.add("缺少必要文件：" + String.join("、", missing));
        }

        // 2) 文件清单：数量 / 类型 / 单文件与总量
        int fileCount = 0;
        long totalBytes = 0;
        Set<String> badExt = new TreeSet<>();
        try {
            List<Path> files = ProjectPathRules.walkSourceFiles(workDir);
            fileCount = files.size();
            for (Path file : files) {
                String rel = ProjectPathRules.relativeUnix(workDir, file);
                if (!ProjectPathRules.hasAllowedExtension(rel)) {
                    badExt.add(rel);
                }
                long size = Files.size(file);
                totalBytes += size;
                if (size > maxFileBytes) {
                    errors.add("单文件超过大小上限（" + (maxFileBytes / 1024) + "KB）：" + rel);
                }
            }
            if (fileCount > maxFiles) {
                errors.add("文件数量超过上限 " + maxFiles + "（当前 " + fileCount + " 个）");
            }
            if (!badExt.isEmpty()) {
                errors.add("存在不允许的文件类型：" + String.join("、", badExt));
            }
            if (totalBytes > maxTotalBytes) {
                errors.add("工程源码总大小超过上限（" + (maxTotalBytes / 1024 / 1024.0) + "MB）");
            }
        } catch (IOException e) {
            errors.add("遍历工程文件失败：" + e.getMessage());
        }

        // 3) package.json 强校验
        Path pkgPath = workDir.resolve("package.json");
        if (Files.isRegularFile(pkgPath)) {
            validatePackageJson(pkgPath, errors);
        }

        // 4) vite.config.js 基本约束（宽松校验，构建阶段兜底）
        Path vitePath = workDir.resolve("vite.config.js");
        if (Files.isRegularFile(vitePath)) {
            String viteText = readQuietly(vitePath);
            if (!viteText.contains("base")) {
                errors.add("vite.config.js 必须配置 base 路径（base: './'）");
            }
            if (!viteText.contains("'@'") && !viteText.contains("\"@\"")) {
                errors.add("vite.config.js 必须配置 @ 路径别名");
            }
        }

        // 5) index.html 入口引用
        Path htmlPath = workDir.resolve("index.html");
        if (Files.isRegularFile(htmlPath)) {
            String html = readQuietly(htmlPath);
            if (!html.contains("src/main.js")) {
                errors.add("index.html 缺少对 src/main.js 的入口脚本引用");
            }
        }

        return new ValidationResult(errors.isEmpty(), errors, fileCount);
    }

    private void validatePackageJson(Path pkgPath, List<String> errors) {
        JsonNode root;
        try {
            root = objectMapper.readTree(Files.readString(pkgPath, StandardCharsets.UTF_8));
        } catch (Exception e) {
            errors.add("package.json 不是合法的 JSON");
            return;
        }
        if (root == null || !root.isObject()) {
            errors.add("package.json 必须是 JSON 对象");
            return;
        }
        JsonNode scripts = root.get("scripts");
        String buildScript = scripts != null && scripts.isObject() && scripts.has("build")
                && scripts.get("build").isTextual() ? scripts.get("build").asText() : null;
        if (buildScript == null || !buildScript.contains("vite build")) {
            errors.add("package.json 不合规：scripts.build 必须为 vite build");
        }
        validateDependencies(root.get("dependencies"), REQUIRED_DEPENDENCIES, "dependencies", errors);
        validateDependencies(root.get("devDependencies"), REQUIRED_DEV_DEPENDENCIES, "devDependencies", errors);
    }

    private void validateDependencies(JsonNode node, Map<String, Integer> expected, String field, List<String> errors) {
        if (node == null || !node.isObject()) {
            errors.add("package.json 不合规：缺少 " + field + "（应包含 " + new TreeSet<>(expected.keySet()) + "）");
            return;
        }
        Set<String> actual = new LinkedHashSet<>();
        Iterator<String> names = node.fieldNames();
        while (names.hasNext()) {
            actual.add(names.next());
        }
        Set<String> expectedNames = new TreeSet<>(expected.keySet());
        Set<String> missing = new TreeSet<>(expectedNames);
        missing.removeAll(actual);
        Set<String> extra = new TreeSet<>(actual);
        extra.removeAll(expectedNames);
        if (!missing.isEmpty()) {
            errors.add("package.json 不合规：" + field + " 缺少依赖 " + missing);
        }
        if (!extra.isEmpty()) {
            errors.add("package.json 不合规：" + field + " 不允许引入额外依赖 " + extra);
        }
        for (Map.Entry<String, Integer> entry : expected.entrySet()) {
            JsonNode verNode = node.get(entry.getKey());
            if (verNode == null || !verNode.isTextual()) {
                continue;
            }
            String version = verNode.asText();
            Integer major = extractMajor(version);
            if (major == null || !major.equals(entry.getValue())) {
                errors.add("package.json 不合规：" + entry.getKey() + " 主版本须为 "
                        + entry.getValue() + ".x（当前 " + version + "）");
            }
        }
    }

    private static Integer extractMajor(String version) {
        if (version == null) {
            return null;
        }
        Matcher m = MAJOR_PATTERN.matcher(version.trim());
        if (!m.find()) {
            return null;
        }
        try {
            return Integer.parseInt(m.group(1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String readQuietly(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    /**
     * 校验结果
     *
     * @param ok        是否通过
     * @param errors    不通过原因列表（可读中文）
     * @param fileCount 源码文件数（排除 node_modules/dist/隐藏项）
     */
    public record ValidationResult(boolean ok, List<String> errors, int fileCount) {
    }
}
