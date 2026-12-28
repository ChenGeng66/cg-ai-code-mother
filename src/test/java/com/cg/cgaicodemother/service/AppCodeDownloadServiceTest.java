package com.cg.cgaicodemother.service;

import com.cg.cgaicodemother.entity.App;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 源码下载打包单测：只打源码、目录过滤、文件过滤、文件名净化、无源码报错 */
class AppCodeDownloadServiceTest {

    @TempDir
    Path tempDir;

    private App app(Long id, String codeGenType, String appName) {
        App app = new App();
        app.setId(id);
        app.setCodeGenType(codeGenType);
        app.setAppName(appName);
        return app;
    }

    private void write(Path base, String rel, String content) throws IOException {
        Path file = base.resolve(rel);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private Map<String, String> unzip(byte[] bytes) throws IOException {
        Map<String, String> map = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                map.put(entry.getName(), new String(zis.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return map;
    }

    @Test
    void vueZipKeepsSourceAndFiltersExcludedFiles() throws IOException {
        Path dir = tempDir.resolve("app-code").resolve("vue_35");
        write(dir, "index.html", "<html></html>");
        write(dir, "package.json", "{}");
        write(dir, "src/App.vue", "<template></template>");
        write(dir, "src/styles/base.css", ":root{}");
        // 应被过滤：依赖/构建产物/隐藏文件与目录
        write(dir, "node_modules/vue/index.js", "dep");
        write(dir, "dist/index.html", "built");
        write(dir, "build/bundle.js", "built");
        write(dir, ".DS_Store", "mac");
        write(dir, ".env", "SECRET=1");
        write(dir, ".git/config", "git");
        write(dir, "src/.env.local", "LOCAL=1");
        write(dir, "src/dist/keep-out.js", "nested-dist");

        AppCodeDownloadService service = new AppCodeDownloadService(tempDir.toString());
        AppCodeDownloadService.DownloadFile file = service.zip(app(35L, "vue", "轻食记 / v2"));

        assertEquals("轻食记 _ v2.zip", file.filename());
        Map<String, String> entries = unzip(file.content());
        String root = "轻食记 _ v2/";
        assertEquals(4, entries.size());
        assertEquals("<html></html>", entries.get(root + "index.html"));
        assertEquals("{}", entries.get(root + "package.json"));
        assertEquals("<template></template>", entries.get(root + "src/App.vue"));
        assertEquals(":root{}", entries.get(root + "src/styles/base.css"));
        assertFalse(entries.keySet().stream().anyMatch(k -> k.contains("node_modules")
                || k.contains("/dist/") || k.contains("/build/") || k.contains(".DS_Store")
                || k.contains(".env") || k.contains(".git")));
    }

    @Test
    void singleAppZipUsesOwnSourceDir() throws IOException {
        Path dir = tempDir.resolve("app-code").resolve("single_7");
        write(dir, "index.html", "<h1>hello</h1>");

        AppCodeDownloadService service = new AppCodeDownloadService(tempDir.toString());
        AppCodeDownloadService.DownloadFile file = service.zip(app(7L, "single", ""));

        assertEquals("app-7.zip", file.filename());
        Map<String, String> entries = unzip(file.content());
        assertEquals(1, entries.size());
        assertTrue(entries.containsKey("app-7/index.html"));
    }

    @Test
    void missingSourceDirThrowsNotFound() {
        AppCodeDownloadService service = new AppCodeDownloadService(tempDir.toString());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.zip(app(99L, "multi", "demo")));
        assertEquals(ErrorCode.NOT_FOUND_ERROR.getCode(), ex.getCode());
    }

    @Test
    void dirWithoutAnyIncludedFileThrowsNotFound() throws IOException {
        Path dir = tempDir.resolve("app-code").resolve("vue_100");
        write(dir, ".DS_Store", "mac");
        write(dir, "node_modules/a.js", "dep");

        AppCodeDownloadService service = new AppCodeDownloadService(tempDir.toString());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.zip(app(100L, "vue", "empty")));
        assertEquals(ErrorCode.NOT_FOUND_ERROR.getCode(), ex.getCode());
    }

    @Test
    void safeBaseNameSanitizesIllegalCharsAndFallback() {
        assertEquals("app-9", AppCodeDownloadService.safeBaseName("  ", 9L));
        assertEquals("app-9", AppCodeDownloadService.safeBaseName("...", 9L));
        assertEquals("app-9", AppCodeDownloadService.safeBaseName(null, 9L));
        assertEquals("a_b_c", AppCodeDownloadService.safeBaseName("a/b:c", 9L));
        assertEquals("我的应用", AppCodeDownloadService.safeBaseName("我的应用", 9L));
        String longName = "长".repeat(80);
        assertEquals(60, AppCodeDownloadService.safeBaseName(longName, 9L).length());
    }
}
