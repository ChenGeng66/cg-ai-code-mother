package com.cg.cgaicodemother.service.ai;

import com.cg.cgaicodemother.ai.dto.GeneratedCode;
import com.cg.cgaicodemother.ai.dto.GeneratedFile;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.utils.AppCodeFileUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** CodeStorage / 文件工具 / 生成类型枚举 单元测试（不依赖 Spring 与数据库） */
class CodeStorageTest {

    @TempDir
    Path uploadDir;

    private CodeStorage storage;

    @BeforeEach
    void setUp() {
        storage = new CodeStorage(uploadDir.toString(), new ObjectMapper());
    }

    @Test
    void enumFromCode_validAndInvalid() {
        assertEquals(AppGenerationTypeEnum.SINGLE, AppGenerationTypeEnum.fromCode("single"));
        assertEquals(AppGenerationTypeEnum.MULTI, AppGenerationTypeEnum.fromCode("multi"));
        assertEquals(List.of("index.html"), AppGenerationTypeEnum.SINGLE.getFilePaths());
        assertEquals(List.of("index.html", "style.css", "script.js"), AppGenerationTypeEnum.MULTI.getFilePaths());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> AppGenerationTypeEnum.fromCode("foo"));
        assertEquals(40000, ex.getCode());
    }

    @Test
    void saveSingle_writesFinalDirAndLeavesNoTempDir() throws Exception {
        GeneratedCode code = new GeneratedCode(
                "single",
                List.of(new GeneratedFile("index.html", "<!DOCTYPE html><html><body>v1</body></html>")),
                "ok");
        String manifest = storage.save(1L, 10L, code);

        Path finalDir = uploadDir.resolve("app-code").resolve("1").resolve("10");
        assertTrue(Files.isRegularFile(finalDir.resolve("index.html")));
        assertEquals("<!DOCTYPE html><html><body>v1</body></html>",
                Files.readString(finalDir.resolve("index.html")));
        assertTrue(manifest.contains("index.html"));
        try (var tempChildren = Files.list(uploadDir.resolve("tmp"))) {
            assertTrue(tempChildren.toList().isEmpty(), "临时目录应已移动，不残留");
        }
    }

    @Test
    void tempDir_usesBizTypeAndSnowflakeId() throws Exception {
        Path tmpRoot = uploadDir.resolve("tmp");
        Path dir = AppCodeFileUtils.createTempDir(tmpRoot, AppGenerationTypeEnum.MULTI);
        assertTrue(Files.isDirectory(dir));
        String name = dir.getFileName().toString();
        assertTrue(name.matches("multi_\\d+"), "临时目录命名应为 {bizType}_{snowflakeId}，实际: " + name);
        AppCodeFileUtils.deleteRecursively(dir);
    }

    @Test
    void overwriteMulti_replacesFilesAndRemovesBackup() throws Exception {
        GeneratedCode v1 = new GeneratedCode("multi", List.of(
                new GeneratedFile("index.html", "<html><link rel=\"stylesheet\" href=\"style.css\"><script src=\"script.js\"></script>v1</html>"),
                new GeneratedFile("style.css", "body{color:red}"),
                new GeneratedFile("script.js", "console.log(1)")
        ), "v1");
        storage.save(2L, 20L, v1);

        GeneratedCode v2 = new GeneratedCode("multi", List.of(
                new GeneratedFile("index.html", "<html><link rel=\"stylesheet\" href=\"style.css\"><script src=\"script.js\"></script>v2</html>"),
                new GeneratedFile("style.css", "body{color:blue}"),
                new GeneratedFile("script.js", "console.log(2)")
        ), "v2");
        storage.overwrite(2L, 20L, v2);

        List<CodeStorage.AppFile> files = storage.readFiles(2L, 20L);
        assertEquals(3, files.size());
        assertTrue(files.stream().anyMatch(f -> f.path().equals("script.js") && f.content().equals("console.log(2)")));
        assertTrue(files.stream().anyMatch(f -> f.path().equals("index.html") && f.content().endsWith("v2</html>")));

        Path userDir = uploadDir.resolve("app-code").resolve("2");
        try (var children = Files.list(userDir)) {
            List<String> names = children.map(p -> p.getFileName().toString()).toList();
            assertEquals(List.of("20"), names, "不应残留 .bak 或临时目录");
        }
    }

    @Test
    void inlinePreview_inlinesCssAndJsAndRemovesLocalRefs() throws Exception {
        GeneratedCode code = new GeneratedCode("multi", List.of(
                new GeneratedFile("index.html",
                        "<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"style.css\"></head>"
                                + "<body><h1>hi</h1><script src=\"script.js\"></script></body></html>"),
                new GeneratedFile("style.css", "h1{color:red}"),
                new GeneratedFile("script.js", "console.log('hi')")
        ), "ok");
        storage.save(3L, 30L, code);

        String html = storage.buildInlineHtml(3L, 30L);
        assertTrue(html.contains("<style>\nh1{color:red}\n</style>"));
        assertTrue(html.contains("<script>\nconsole.log('hi')\n</script>"));
        assertFalse(html.contains("href=\"style.css\""));
        assertFalse(html.contains("src=\"script.js\""));
    }

    @Test
    void cleanupExpiredTempDirs_removesOnlyExpired() throws Exception {
        Path tmpRoot = uploadDir.resolve("tmp");
        Path expired = AppCodeFileUtils.createTempDir(tmpRoot, AppGenerationTypeEnum.SINGLE);
        Path fresh = AppCodeFileUtils.createTempDir(tmpRoot, AppGenerationTypeEnum.SINGLE);
        Files.setLastModifiedTime(expired, java.nio.file.attribute.FileTime.from(Instant.now().minus(Duration.ofHours(48))));

        int cleaned = AppCodeFileUtils.cleanupExpiredTempDirs(tmpRoot, Duration.ofHours(24));
        assertEquals(1, cleaned);
        assertFalse(Files.exists(expired));
        assertTrue(Files.exists(fresh));
    }

    @Test
    void saveRejectsTraversalPath() {
        GeneratedCode bad = new GeneratedCode("single",
                List.of(new GeneratedFile("../evil.html", "<html></html>")), "bad");
        BusinessException ex = assertThrows(BusinessException.class, () -> storage.save(4L, 40L, bad));
        assertNotNull(ex.getMessage());
        assertFalse(Files.exists(uploadDir.resolve("app-code").resolve("4").resolve("40")));
    }
}
