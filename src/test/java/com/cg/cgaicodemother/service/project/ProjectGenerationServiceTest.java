package com.cg.cgaicodemother.service.project;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ProjectGenerationService 文本处理单测：消息正文保留换行、摘要压缩空白、超长截断 */
class ProjectGenerationServiceTest {

    @Test
    void contentKeepsNewlinesAndTrimsOuterWhitespace() {
        String text = "\n\n生成计划：\n1. 查看模板结构\n2. 创建页面\n\n3. 完成\n\n";
        assertEquals("生成计划：\n1. 查看模板结构\n2. 创建页面\n\n3. 完成",
                ProjectGenerationService.buildContent(text, "fallback"));
    }

    @Test
    void contentFallsBackWhenBlank() {
        assertEquals("已生成工程项目（3 个文件）",
                ProjectGenerationService.buildContent(null, "已生成工程项目（3 个文件）"));
        assertEquals("已生成工程项目（3 个文件）",
                ProjectGenerationService.buildContent("  \n\t ", "已生成工程项目（3 个文件）"));
    }

    @Test
    void contentTruncatesWhenTooLong() {
        String longText = "计".repeat(ProjectGenerationService.CONTENT_MAX_LENGTH + 50);
        String content = ProjectGenerationService.buildContent(longText, "fallback");
        assertEquals(ProjectGenerationService.CONTENT_MAX_LENGTH + 1, content.length());
        assertTrue(content.endsWith("…"));
    }

    @Test
    void closingTrackerKeepsOnlyLastSegment() {
        ProjectGenerationService.ClosingTextTracker tracker = new ProjectGenerationService.ClosingTextTracker();
        tracker.append("生成计划：");
        tracker.append("\n1. 查看结构");
        tracker.discardSegment(); // 转入工具调用：丢弃计划段
        tracker.append("正在创建页面");
        tracker.discardSegment(); // 转入工具调用：丢弃过程段
        tracker.append("已完成待办清单页面，");
        tracker.append("支持添加、完成与筛选。");
        assertEquals("已完成待办清单页面，支持添加、完成与筛选。", tracker.closingText());
    }

    @Test
    void closingTrackerIsBlankWhenNoTextAfterLastTool() {
        ProjectGenerationService.ClosingTextTracker tracker = new ProjectGenerationService.ClosingTextTracker();
        tracker.append("正在写入文件");
        tracker.discardSegment();
        assertEquals("", tracker.closingText());
    }

    @Test
    void summaryCompactsWhitespaceAndTruncates() {
        assertEquals("生成计划： 1. 查看 2. 创建",
                ProjectGenerationService.buildSummary("\n生成计划：\n1. 查看\n2. 创建\n", "fallback"));
        String longText = "摘".repeat(150);
        assertEquals(100, ProjectGenerationService.buildSummary(longText, "fallback").length());
        assertEquals("fallback", ProjectGenerationService.buildSummary("  ", "fallback"));
    }
}
