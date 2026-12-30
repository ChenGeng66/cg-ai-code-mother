package com.cg.cgaicodemother.utils;

import com.cg.cgaicodemother.dto.VisualSelectionDTO;
import com.cg.cgaicodemother.vo.VisualSelectionVO;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 选中元素摘要归一化与 JSON 解析单测（方案 21 4.2 / 4.3）：
 * 白名单过滤、空白归一、字段上限与容错解析。
 */
class VisualSelectionJsonUtilsTest {

    @Test
    void toJsonNullReturnsNull() {
        assertNull(VisualSelectionJsonUtils.toJson(null));
    }

    @Test
    void toJsonParseRoundTrip() {
        VisualSelectionDTO dto = new VisualSelectionDTO();
        dto.setTag("h3");
        dto.setText("标题");
        dto.setId("t1");
        dto.setClasses(List.of("a", "b"));
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("role", "heading");
        dto.setAttrs(attrs);
        dto.setPath("main > h3");
        dto.setRoute("#/home");
        dto.setPageTitle("首页");

        String json = VisualSelectionJsonUtils.toJson(dto);
        assertNotNull(json);
        VisualSelectionVO vo = VisualSelectionJsonUtils.parse(json);
        assertNotNull(vo);
        assertEquals("h3", vo.getTag());
        assertEquals("标题", vo.getText());
        assertEquals("t1", vo.getId());
        assertEquals(List.of("a", "b"), vo.getClasses());
        assertEquals("heading", vo.getAttrs().get("role"));
        assertEquals("main > h3", vo.getPath());
        assertEquals("#/home", vo.getRoute());
        assertEquals("首页", vo.getPageTitle());
    }

    @Test
    void parseBlankOrInvalidReturnsNull() {
        assertNull(VisualSelectionJsonUtils.parse(null));
        assertNull(VisualSelectionJsonUtils.parse("   "));
        assertNull(VisualSelectionJsonUtils.parse("not-json"));
        assertNull(VisualSelectionJsonUtils.parse("null"));
    }

    @Test
    void parseIgnoresUnknownFieldsAndFillsDefaultTag() {
        VisualSelectionVO vo = VisualSelectionJsonUtils.parse(
                "{\"text\":\"点击\",\"unknown\":1,\"value\":\"秘密\"}");
        assertNotNull(vo);
        assertEquals("element", vo.getTag());
        assertEquals("点击", vo.getText());
    }

    @Test
    void parseTruncatesOverlongFieldsAndFiltersAttrs() {
        String big = "x".repeat(500);
        String json = "{\"tag\":\"" + big + "\",\"text\":\"" + big + "\",\"id\":\"" + big + "\","
                + "\"classes\":[\"" + big + "\"],"
                + "\"attrs\":{\"onclick\":\"evil\",\"aria-label\":\"" + big + "\"},"
                + "\"path\":\"" + big + "\",\"route\":\"" + big + "\",\"pageTitle\":\"" + big + "\"}";
        VisualSelectionVO vo = VisualSelectionJsonUtils.parse(json);
        assertNotNull(vo);
        assertEquals(VisualSelectionDTO.MAX_TAG, vo.getTag().length());
        assertEquals(VisualSelectionDTO.MAX_TEXT, vo.getText().length());
        assertEquals(VisualSelectionDTO.MAX_ID, vo.getId().length());
        assertEquals(VisualSelectionDTO.MAX_CLASS_LENGTH, vo.getClasses().get(0).length());
        assertTrue(!vo.getAttrs().containsKey("onclick"));
        assertEquals(VisualSelectionDTO.MAX_ATTR_VALUE, vo.getAttrs().get("aria-label").length());
        assertEquals(VisualSelectionDTO.MAX_PATH, vo.getPath().length());
        assertEquals(VisualSelectionDTO.MAX_ROUTE, vo.getRoute().length());
        assertEquals(VisualSelectionDTO.MAX_PAGE_TITLE, vo.getPageTitle().length());
    }

    @Test
    void parseCapsCollectionSizes() {
        StringBuilder classes = new StringBuilder();
        for (int i = 0; i < 15; i++) {
            if (i > 0) {
                classes.append(',');
            }
            classes.append("\"c").append(i).append("\"");
        }
        StringBuilder attrs = new StringBuilder();
        for (int i = 0; i < 15; i++) {
            if (i > 0) {
                attrs.append(',');
            }
            attrs.append("\"aria-label").append(i).append("\":\"v\"");
        }
        // aria-label 不在白名单（白名单是 aria-label 本身），改用白名单键 title 重复键无法区分，这里用 role/name/alt 等白名单键
        attrs = new StringBuilder();
        String[] keys = {"aria-label", "placeholder", "title", "alt", "name", "type", "role", "href"};
        for (String k : keys) {
            if (attrs.length() > 0) {
                attrs.append(',');
            }
            attrs.append('"').append(k).append("\":\"v\"");
        }
        String json = "{\"tag\":\"div\",\"classes\":[" + classes + "],\"attrs\":{" + attrs + "}}";
        VisualSelectionVO vo = VisualSelectionJsonUtils.parse(json);
        assertNotNull(vo);
        assertEquals(VisualSelectionDTO.MAX_CLASSES, vo.getClasses().size());
        assertEquals(keys.length, vo.getAttrs().size());
    }

    @Test
    void normalizeTrimsMergesWhitespaceLowercasesTagAndFiltersAttrs() {
        VisualSelectionDTO d = new VisualSelectionDTO();
        d.setTag("  H3 ");
        d.setText("  活动\n\t策划  ");
        d.setId("  t 1 ");
        d.setClasses(new ArrayList<>(List.of("  a  b ", "   ", "c")));
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("aria-label", "  标题  文案 ");
        attrs.put("onclick", "evil()");
        attrs.put("placeholder", "   ");
        d.setAttrs(attrs);
        d.setPath("  main  >  h3 ");
        VisualSelectionDTO n = d.normalize();
        assertEquals("h3", n.getTag());
        assertEquals("活动 策划", n.getText());
        assertEquals("t 1", n.getId());
        assertEquals(List.of("a b", "c"), n.getClasses());
        assertEquals("标题 文案", n.getAttrs().get("aria-label"));
        assertEquals(1, n.getAttrs().size());
        assertEquals("main > h3", n.getPath());
    }

    @Test
    void normalizeCapsClassesAndAttrs() {
        VisualSelectionDTO d = new VisualSelectionDTO();
        d.setTag("div");
        List<String> classes = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            classes.add("c" + i);
        }
        d.setClasses(classes);
        Map<String, String> attrs = new LinkedHashMap<>();
        String[] keys = {"aria-label", "placeholder", "title", "alt", "name", "type", "role", "href"};
        for (String k : keys) {
            attrs.put(k, "v");
        }
        d.setAttrs(attrs);
        VisualSelectionDTO n = d.normalize();
        assertEquals(VisualSelectionDTO.MAX_CLASSES, n.getClasses().size());
        assertEquals(keys.length, n.getAttrs().size());
    }
}
