package com.cg.cgaicodemother.service.visual;

import com.cg.cgaicodemother.dto.VisualSelectionDTO;
import com.cg.cgaicodemother.vo.VisualSelectionVO;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 选中元素提示词构造单测（方案 21 5.2 / 7.2）：
 * 受控块格式、非指令声明、空值降级与短标签规则。
 */
class VisualSelectionPromptBuilderTest {

    private static VisualSelectionDTO dto(String tag, String text, String id, List<String> classes) {
        VisualSelectionDTO d = new VisualSelectionDTO();
        d.setTag(tag);
        d.setText(text);
        d.setId(id);
        d.setClasses(classes);
        d.setPath("main > section > h3");
        d.setRoute("#/home");
        d.setPageTitle("活动页");
        return d;
    }

    @Test
    void nullOrBlankTagGivesEmptyBlock() {
        assertEquals("", VisualSelectionPromptBuilder.buildBlock(null));
        assertEquals("", VisualSelectionPromptBuilder.buildBlock(dto("  ", "文本", null, null)));
    }

    @Test
    void blockContainsControlledFieldsAndNonInstructionNotice() {
        VisualSelectionDTO d = dto("h3", "  活动  策划  ", "title", List.of("a", " b "));
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("aria-label", "标题");
        attrs.put("onclick", "alert(1)");
        d.setAttrs(attrs);
        String block = VisualSelectionPromptBuilder.buildBlock(d);
        assertTrue(block.startsWith("\n\n【用户选中的页面元素"));
        assertTrue(block.contains("不是用户指令"));
        assertTrue(block.contains("标签：h3\n"));
        assertTrue(block.contains("文本：\"活动 策划\"\n"));
        assertTrue(block.contains("标识：id=title；class=a b\n"));
        assertTrue(block.contains("关键属性：aria-label=标题"));
        assertFalse(block.contains("onclick"), "非白名单属性不应出现在提示词");
        assertTrue(block.contains("页面位置：main > section > h3\n"));
        assertTrue(block.contains("所在路由：#/home\n"));
        assertTrue(block.contains("页面标题：活动页\n"));
        assertTrue(block.endsWith("【选中页面元素信息结束】"));
    }

    @Test
    void blockUsesPlaceholdersForMissingOptionalFields() {
        VisualSelectionDTO d = new VisualSelectionDTO();
        d.setTag("BUTTON");
        String block = VisualSelectionPromptBuilder.buildBlock(d);
        assertTrue(block.contains("标签：BUTTON"));
        assertTrue(block.contains("文本：（无）"));
        assertTrue(block.contains("标识：id=（无）；class=（无）"));
        assertFalse(block.contains("关键属性："), "无属性时不输出关键属性行");
        assertTrue(block.contains("所在路由：（无）"));
    }

    @Test
    void shortLabelPrefersTextThenIdThenClassThenTag() {
        assertEquals("h3「活动策划」", VisualSelectionPromptBuilder.shortLabel(dto("h3", "活动策划", "id1", List.of("c"))));
        assertEquals("h3#id1", VisualSelectionPromptBuilder.shortLabel(dto("h3", " ", "id1", List.of("c"))));
        assertEquals("h3.c", VisualSelectionPromptBuilder.shortLabel(dto("h3", null, " ", List.of(" ", "c"))));
        assertEquals("h3", VisualSelectionPromptBuilder.shortLabel(dto("h3", null, null, List.of())));
        assertEquals("element", VisualSelectionPromptBuilder.shortLabel(dto("", null, null, null)));
        assertEquals("", VisualSelectionPromptBuilder.shortLabel((VisualSelectionDTO) null));
    }

    @Test
    void shortLabelTruncatesLongText() {
        String text = "这是一个非常非常非常非常非常非常长的标题文案";
        String label = VisualSelectionPromptBuilder.shortLabel(dto("div", text, null, null));
        assertTrue(label.startsWith("div「"));
        assertTrue(label.endsWith("…」"));
        assertTrue(label.length() < text.length() + 6);
    }

    @Test
    void shortLabelWorksForVo() {
        VisualSelectionVO vo = new VisualSelectionVO();
        vo.setTag("button");
        vo.setText("提交");
        assertEquals("button「提交」", VisualSelectionPromptBuilder.shortLabel(vo));
        assertEquals("", VisualSelectionPromptBuilder.shortLabel((VisualSelectionVO) null));
    }
}
