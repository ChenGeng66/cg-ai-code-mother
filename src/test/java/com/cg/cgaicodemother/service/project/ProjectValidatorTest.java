package com.cg.cgaicodemother.service.project;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ProjectValidator 单元测试：模板基线、必要文件、package.json 强校验、配置与限额 */
class ProjectValidatorTest {

    private final ProjectValidator validator =
            new ProjectValidator(new ObjectMapper(), 30, 204800, 1572864);

    private static Path templateDir() {
        try {
            return Path.of(Thread.currentThread().getContextClassLoader()
                    .getResource("templates/vue-project").toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Path copyTemplate(Path dir) throws IOException {
        Path src = templateDir();
        try (Stream<Path> stream = Files.walk(src)) {
            stream.forEach(p -> {
                try {
                    Path target = dir.resolve(src.relativize(p).toString());
                    if (Files.isDirectory(p)) {
                        Files.createDirectories(target);
                    } else {
                        Files.createDirectories(target.getParent());
                        Files.copy(p, target);
                    }
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
        }
        return dir;
    }

    private static void write(Path dir, String rel, String content) throws IOException {
        Path file = dir.resolve(rel);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static void deleteTree(Path dir) throws IOException {
        try (Stream<Path> stream = Files.walk(dir)) {
            stream.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.delete(p);
                } catch (IOException ignored) {
                }
            });
        }
    }

    private static boolean hasError(ProjectValidator.ValidationResult r, String keyword) {
        return r.errors().stream().anyMatch(e -> e.contains(keyword));
    }

    @Test
    void templateValid(@TempDir Path dir) throws IOException {
        copyTemplate(dir);
        ProjectValidator.ValidationResult r = validator.validate(dir);
        assertTrue(r.ok(), String.join("; ", r.errors()));
        assertTrue(r.fileCount() >= 8);
    }

    @Test
    void missingRequiredFileRejected(@TempDir Path dir) throws IOException {
        copyTemplate(dir);
        Files.delete(dir.resolve("src/App.vue"));
        ProjectValidator.ValidationResult r = validator.validate(dir);
        assertFalse(r.ok());
        assertTrue(hasError(r, "缺少必要文件"));
        assertTrue(hasError(r, "src/App.vue"));
    }

    @Test
    void extraDependencyRejected(@TempDir Path dir) throws IOException {
        copyTemplate(dir);
        String pkg = Files.readString(dir.resolve("package.json"), StandardCharsets.UTF_8);
        pkg = pkg.replace("\"vue-router\"", "\"pinia\": \"^2.0.0\", \"vue-router\"");
        write(dir, "package.json", pkg);
        ProjectValidator.ValidationResult r = validator.validate(dir);
        assertFalse(r.ok());
        assertTrue(hasError(r, "不允许引入额外依赖"));
        assertTrue(hasError(r, "pinia"));
    }

    @Test
    void missingDependencyRejected(@TempDir Path dir) throws IOException {
        copyTemplate(dir);
        ObjectMapper mapper = new ObjectMapper();
        var root = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(
                Files.readString(dir.resolve("package.json"), StandardCharsets.UTF_8));
        ((com.fasterxml.jackson.databind.node.ObjectNode) root.get("dependencies")).remove("vue-router");
        write(dir, "package.json", mapper.writeValueAsString(root));
        ProjectValidator.ValidationResult r = validator.validate(dir);
        assertFalse(r.ok());
        assertTrue(hasError(r, "缺少依赖"));
        assertTrue(hasError(r, "vue-router"));
    }

    @Test
    void wrongMajorVersionRejected(@TempDir Path dir) throws IOException {
        copyTemplate(dir);
        String pkg = Files.readString(dir.resolve("package.json"), StandardCharsets.UTF_8);
        pkg = pkg.replaceAll("\"vue\"\\s*:\\s*\"[^\"]+\"", "\"vue\": \"^2.7.0\"");
        write(dir, "package.json", pkg);
        ProjectValidator.ValidationResult r = validator.validate(dir);
        assertFalse(r.ok());
        assertTrue(hasError(r, "主版本须为 3"));
    }

    @Test
    void badBuildScriptRejected(@TempDir Path dir) throws IOException {
        copyTemplate(dir);
        String pkg = Files.readString(dir.resolve("package.json"), StandardCharsets.UTF_8);
        pkg = pkg.replaceAll("\"build\"\\s*:\\s*\"[^\"]+\"", "\"build\": \"webpack --mode production\"");
        write(dir, "package.json", pkg);
        ProjectValidator.ValidationResult r = validator.validate(dir);
        assertFalse(r.ok());
        assertTrue(hasError(r, "scripts.build"));
    }

    @Test
    void invalidPackageJsonRejected(@TempDir Path dir) throws IOException {
        copyTemplate(dir);
        write(dir, "package.json", "{not-json");
        ProjectValidator.ValidationResult r = validator.validate(dir);
        assertFalse(r.ok());
        assertTrue(hasError(r, "不是合法的 JSON"));
    }

    @Test
    void disallowedExtensionRejected(@TempDir Path dir) throws IOException {
        copyTemplate(dir);
        write(dir, "src/tool.exe", "binary");
        ProjectValidator.ValidationResult r = validator.validate(dir);
        assertFalse(r.ok());
        assertTrue(hasError(r, "不允许的文件类型"));
        assertTrue(hasError(r, "src/tool.exe"));
    }

    @Test
    void tooManyFilesRejected(@TempDir Path dir) throws IOException {
        copyTemplate(dir);
        ProjectValidator strict = new ProjectValidator(new ObjectMapper(), 3, 204800, 1572864);
        ProjectValidator.ValidationResult r = strict.validate(dir);
        assertFalse(r.ok());
        assertTrue(hasError(r, "文件数量超过上限 3"));
    }

    @Test
    void viteConfigWithoutBaseRejected(@TempDir Path dir) throws IOException {
        copyTemplate(dir);
        write(dir, "vite.config.js", "export default { plugins: [] }\n");
        ProjectValidator.ValidationResult r = validator.validate(dir);
        assertFalse(r.ok());
        assertTrue(hasError(r, "必须配置 base"));
        assertTrue(hasError(r, "@ 路径别名"));
    }

    @Test
    void indexWithoutMainJsRejected(@TempDir Path dir) throws IOException {
        copyTemplate(dir);
        write(dir, "index.html", "<!DOCTYPE html><html><body><div id=\"app\"></div></body></html>");
        ProjectValidator.ValidationResult r = validator.validate(dir);
        assertFalse(r.ok());
        assertTrue(hasError(r, "src/main.js"));
    }

    @Test
    void oversizedFileRejected(@TempDir Path dir) throws IOException {
        copyTemplate(dir);
        write(dir, "src/big.js", "x".repeat(4096));
        ProjectValidator tiny = new ProjectValidator(new ObjectMapper(), 30, 1024, 1572864);
        ProjectValidator.ValidationResult r = tiny.validate(dir);
        assertFalse(r.ok());
        assertTrue(hasError(r, "单文件超过大小上限"));
    }
}
