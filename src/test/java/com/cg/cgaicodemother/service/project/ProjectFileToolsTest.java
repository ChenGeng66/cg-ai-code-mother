package com.cg.cgaicodemother.service.project;

import com.cg.cgaicodemother.vo.ToolCallVO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ProjectFileTools 单元测试：正常读写删、越界/超限拒绝、轨迹记录 */
class ProjectFileToolsTest {

    private static ProjectFileTools tools(Path dir, List<ToolCallVO> trace, int maxFiles, long maxFileBytes, long maxTotalBytes) {
        return new ProjectFileTools(dir, trace, maxFiles, maxFileBytes, maxTotalBytes);
    }

    @Test
    void writeReadListDeleteFlow(@TempDir Path dir) throws IOException {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);

        String w = t.write_file("src/App.vue", "<template><div>hi</div></template>");
        assertTrue(w.startsWith("已写入文件"), w);

        String r = t.read_file("src/App.vue");
        assertTrue(r.contains("<template><div>hi</div></template>"), r);

        String l = t.list_files();
        assertTrue(l.contains("src/App.vue"), l);

        String d = t.delete_file("src/App.vue");
        assertTrue(d.startsWith("已删除文件"), d);
        assertFalse(Files.exists(dir.resolve("src/App.vue")));

        assertEquals(4, trace.size());
        assertTrue(trace.stream().allMatch(c -> "success".equals(c.getStatus())));
    }

    @Test
    void pathTraversalRejected(@TempDir Path dir) throws IOException {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        String res = t.write_file("../escape.js", "alert(1)");
        assertTrue(res.startsWith("写入失败"), res);
        assertFalse(Files.exists(dir.getParent().resolve("escape.js")));
        assertEquals(1, trace.size());
        assertEquals("failed", trace.get(0).getStatus());
    }

    @Test
    void absolutePathRejected(@TempDir Path dir) {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        String res = t.write_file("/tmp/evil.js", "x");
        assertTrue(res.startsWith("写入失败"), res);
        assertEquals("failed", trace.get(0).getStatus());
    }

    @Test
    void hiddenAndExcludedDirRejected(@TempDir Path dir) {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        assertTrue(t.write_file("node_modules/pkg/index.js", "x").startsWith("写入失败"));
        assertTrue(t.write_file(".env", "x").startsWith("写入失败"));
        assertTrue(t.write_file("dist/index.html", "x").startsWith("写入失败"));
    }

    @Test
    void disallowedExtensionRejected(@TempDir Path dir) {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        String res = t.write_file("scripts/run.sh", "rm -rf /");
        assertTrue(res.contains("不支持的文件类型"), res);
    }

    @Test
    void fileTooLargeRejected(@TempDir Path dir) {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 1024, 100000);
        String res = t.write_file("src/big.js", "a".repeat(1025));
        assertTrue(res.contains("单文件超过大小上限"), res);
        assertFalse(Files.exists(dir.resolve("src/big.js")));
    }

    @Test
    void fileCountLimitRejectedButOverwriteAllowed(@TempDir Path dir) {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 2, 204800, 1572864);
        assertTrue(t.write_file("a.js", "1").startsWith("已写入"));
        assertTrue(t.write_file("b.js", "2").startsWith("已写入"));
        String third = t.write_file("c.js", "3");
        assertTrue(third.contains("文件数量超过上限 2"), third);
        // 覆盖已有文件不计入新增
        assertTrue(t.write_file("a.js", "updated").startsWith("已写入"));
    }

    @Test
    void totalSizeLimitRejected(@TempDir Path dir) {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 1024, 1500);
        assertTrue(t.write_file("a.js", "a".repeat(800)).startsWith("已写入"));
        String res = t.write_file("b.js", "b".repeat(800));
        assertTrue(res.contains("总大小超过上限"), res);
    }

    @Test
    void readMissingFileReturnsFailure(@TempDir Path dir) {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        String res = t.read_file("src/not-exist.js");
        assertTrue(res.startsWith("读取失败"), res);
        assertEquals("failed", trace.get(0).getStatus());
    }

    @Test
    void listSkipsExcludedAndHiddenDirs(@TempDir Path dir) throws IOException {
        Files.createDirectories(dir.resolve("src"));
        Files.writeString(dir.resolve("src/a.js"), "a", StandardCharsets.UTF_8);
        Files.createDirectories(dir.resolve("node_modules/x"));
        Files.writeString(dir.resolve("node_modules/x/index.js"), "x", StandardCharsets.UTF_8);
        Files.createDirectories(dir.resolve("dist"));
        Files.writeString(dir.resolve("dist/index.html"), "d", StandardCharsets.UTF_8);
        Files.writeString(dir.resolve(".hidden.js"), "h", StandardCharsets.UTF_8);
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        String res = t.list_files();
        assertTrue(res.contains("src/a.js"), res);
        assertFalse(res.contains("node_modules"), res);
        assertFalse(res.contains("dist/"), res);
        assertFalse(res.contains(".hidden.js"), res);
        assertTrue(trace.get(0).getSummary().contains("共 1 个文件"), trace.get(0).getSummary());
    }
}
