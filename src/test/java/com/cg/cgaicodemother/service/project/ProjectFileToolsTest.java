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
        assertEquals("create", trace.get(0).getAction());
        assertEquals(null, trace.get(1).getAction());
        assertEquals(null, trace.get(2).getAction());
        assertEquals("delete", trace.get(3).getAction());
    }

    @Test
    void latestContentTracksWriteEditAndDelete(@TempDir Path dir) {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        assertEquals(null, t.latestContent("src/a.js"));

        t.write_file("src/a.js", "const a = 1;");
        assertEquals("const a = 1;", t.latestContent("src/a.js"));
        // 路径按工具相同规则归一化（去首尾空白）后命中
        assertEquals("const a = 1;", t.latestContent(" src/a.js "));

        t.edit_file("src/a.js", "1", "2");
        assertEquals("const a = 2;", t.latestContent("src/a.js"));

        // 失败写入不更新内容
        t.write_file("src/a.js", "x".repeat(300000));
        assertEquals("const a = 2;", t.latestContent("src/a.js"));

        t.delete_file("src/a.js");
        assertEquals(null, t.latestContent("src/a.js"));
        assertEquals(null, t.latestContent("../escape.js"));
    }

    @Test
    void writeFileActionDistinguishesCreateModifyAndInitialGeneration(@TempDir Path dir) throws IOException {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        t.write_file("src/a.js", "1");
        t.write_file("src/a.js", "2");
        assertEquals("create", trace.get(0).getAction());
        assertEquals("modify", trace.get(1).getAction());

        // 首次生成：覆盖模板种子文件也算本轮新增
        List<ToolCallVO> initialTrace = new ArrayList<>();
        ProjectFileTools initial = new ProjectFileTools(dir, initialTrace, 30, 204800, 1572864, true);
        initial.write_file("src/a.js", "3");
        assertEquals("create", initialTrace.get(0).getAction());
        initial.edit_file("src/a.js", "3", "4");
        assertEquals("create", initialTrace.get(1).getAction());

        // 修改场景：edit_file 记为修改
        t.edit_file("src/a.js", "4", "5");
        assertEquals("modify", trace.get(trace.size() - 1).getAction());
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

    @Test
    void editFileReplacesOnlyUniqueSnippet(@TempDir Path dir) throws IOException {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        t.write_file("src/styles/base.css", ":root {\n  --color-primary: #4f46e5;\n  --color-bg: #ffffff;\n}\n");
        String res = t.edit_file("src/styles/base.css", "--color-primary: #4f46e5;", "--color-primary: #f97316;");
        assertTrue(res.startsWith("已修改文件"), res);
        String content = Files.readString(dir.resolve("src/styles/base.css"), StandardCharsets.UTF_8);
        assertTrue(content.contains("--color-primary: #f97316;"), content);
        assertTrue(content.contains("--color-bg: #ffffff;"), content);
        ToolCallVO last = trace.get(trace.size() - 1);
        assertEquals("edit_file", last.getTool());
        assertEquals("success", last.getStatus());
    }

    @Test
    void editFileMissingSnippetFails(@TempDir Path dir) throws IOException {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        t.write_file("src/styles/base.css", "body { color: #333; }");
        String res = t.edit_file("src/styles/base.css", "color: #999;", "color: #000;");
        assertTrue(res.startsWith("修改失败"), res);
        assertTrue(res.contains("未找到 old_string"), res);
        assertTrue(Files.readString(dir.resolve("src/styles/base.css"), StandardCharsets.UTF_8).contains("#333"));
        assertEquals("failed", trace.get(trace.size() - 1).getStatus());
    }

    @Test
    void editFileAmbiguousSnippetFails(@TempDir Path dir) throws IOException {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        t.write_file("src/a.js", "const a = '#fff';\nconst b = '#fff';\n");
        String res = t.edit_file("src/a.js", "'#fff'", "'#000'");
        assertTrue(res.startsWith("修改失败"), res);
        assertTrue(res.contains("出现多次"), res);
        assertEquals(2, Files.readString(dir.resolve("src/a.js"), StandardCharsets.UTF_8).split("#fff", -1).length - 1);
        assertEquals("failed", trace.get(trace.size() - 1).getStatus());
    }

    @Test
    void editFileEmptyReplacementDeletesSnippet(@TempDir Path dir) throws IOException {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        t.write_file("src/a.js", "line1\nline2\nline3");
        String res = t.edit_file("src/a.js", "line2\n", "");
        assertTrue(res.startsWith("已修改文件"), res);
        assertEquals("line1\nline3", Files.readString(dir.resolve("src/a.js"), StandardCharsets.UTF_8));
    }

    @Test
    void editFileRejectsMissingFileAndBadPaths(@TempDir Path dir) {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        assertTrue(t.edit_file("src/none.js", "a", "b").startsWith("修改失败"));
        assertTrue(t.edit_file("../evil.js", "a", "b").startsWith("修改失败"));
        assertTrue(t.edit_file("scripts/run.sh", "a", "b").contains("不支持的文件类型"));
        assertTrue(trace.stream().allMatch(c -> "failed".equals(c.getStatus())));
    }

    @Test
    void editFileRejectsEmptyOldOrUnchanged(@TempDir Path dir) throws IOException {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        t.write_file("src/a.js", "const x = 1;");
        assertTrue(t.edit_file("src/a.js", "", "x").contains("old_string 不能为空"));
        assertTrue(t.edit_file("src/a.js", "const x = 1;", "const x = 1;").contains("无需修改"));
    }

    @Test
    void editFileNewContentTooLargeRejected(@TempDir Path dir) throws IOException {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 20, 100000);
        t.write_file("src/a.js", "1234567890");
        String res = t.edit_file("src/a.js", "1234567890", "1234567890123456789012345");
        assertTrue(res.contains("单文件超过大小上限"), res);
        assertEquals("1234567890", Files.readString(dir.resolve("src/a.js"), StandardCharsets.UTF_8));
    }

    @Test
    void editFileReplaceAllReplacesEveryOccurrence(@TempDir Path dir) throws IOException {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        t.write_file("src/a.js", "const a = '#fff';\nconst b = '#fff';\nconst c = '#fff';\nconst d = '#000';");
        String res = t.edit_file("src/a.js", "'#fff'", "'#111'", Boolean.TRUE);
        assertTrue(res.startsWith("已修改文件"), res);
        assertTrue(res.contains("替换 3 处"), res);
        String content = Files.readString(dir.resolve("src/a.js"), StandardCharsets.UTF_8);
        assertEquals(0, content.split("#fff", -1).length - 1, content);
        assertEquals(3, content.split("'#111'", -1).length - 1, content);
        assertTrue(content.contains("'#000'"), content);
        ToolCallVO last = trace.get(trace.size() - 1);
        assertEquals("success", last.getStatus());
        assertTrue(last.getSummary().contains("批量替换 3 处"), last.getSummary());
    }

    @Test
    void editFileReplaceAllNoMatchFails(@TempDir Path dir) throws IOException {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        t.write_file("src/a.js", "const a = 1;");
        String res = t.edit_file("src/a.js", "const a = 2;", "const a = 3;", Boolean.TRUE);
        assertTrue(res.startsWith("修改失败"), res);
        assertTrue(res.contains("未找到 old_string"), res);
        assertEquals("failed", trace.get(trace.size() - 1).getStatus());
    }

    @Test
    void editFileReplaceAllFalseStillRequiresUnique(@TempDir Path dir) throws IOException {
        List<ToolCallVO> trace = new ArrayList<>();
        ProjectFileTools t = tools(dir, trace, 30, 204800, 1572864);
        t.write_file("src/a.js", "a\na\n");
        String res = t.edit_file("src/a.js", "a", "b", Boolean.FALSE);
        assertTrue(res.startsWith("修改失败"), res);
        assertTrue(res.contains("replace_all=true"), res);
        assertEquals("a\na\n", Files.readString(dir.resolve("src/a.js"), StandardCharsets.UTF_8));
    }
}
