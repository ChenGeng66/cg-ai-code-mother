package com.cg.cgaicodemother.service;

import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AppChatFacade 选中元素前置校验单测（方案 21 4.3）：
 * 首次生成 / 未填需求 / 标签为空 / 超限 → 40000，且不进入落库与限流。
 */
class AppChatFacadeSelectionValidationTest {

    private Object invokeNormalize(boolean first, String selectionJson) throws Exception {
        AppChatFacade facade = new AppChatFacade(null, null, null, null, null, null, null, null, null, null);
        Method m = AppChatFacade.class.getDeclaredMethod(
                "normalizeVisualSelection", com.cg.cgaicodemother.dto.ChatToGenCodeDTO.class, boolean.class);
        m.setAccessible(true);
        com.cg.cgaicodemother.dto.ChatToGenCodeDTO dto = new com.cg.cgaicodemother.dto.ChatToGenCodeDTO();
        dto.setAppId(1L);
        dto.setMessage("把标题改成红色");
        if (selectionJson != null) {
            com.cg.cgaicodemother.dto.VisualSelectionDTO sel =
                    new com.fasterxml.jackson.databind.ObjectMapper()
                            .readValue(selectionJson, com.cg.cgaicodemother.dto.VisualSelectionDTO.class);
            dto.setVisualSelection(sel);
        }
        try {
            return m.invoke(facade, dto, first);
        } catch (InvocationTargetException e) {
            throw (Exception) e.getCause();
        }
    }

    @Test
    void nullSelectionReturnsNull() throws Exception {
        assertEquals(null, invokeNormalize(false, null));
    }

    @Test
    void firstGenerationWithSelectionRejected() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> invokeNormalize(true, "{\"tag\":\"h3\",\"text\":\"标题\"}"));
        assertEquals(ErrorCode.PARAMS_ERROR.getCode(), e.getCode());
        assertEquals("首次生成不支持选择页面元素", e.getMessage());
    }

    @Test
    void blankMessageWithSelectionRejected() throws Exception {
        AppChatFacade facade = new AppChatFacade(null, null, null, null, null, null, null, null, null, null);
        Method m = AppChatFacade.class.getDeclaredMethod(
                "normalizeVisualSelection", com.cg.cgaicodemother.dto.ChatToGenCodeDTO.class, boolean.class);
        m.setAccessible(true);
        com.cg.cgaicodemother.dto.ChatToGenCodeDTO dto = new com.cg.cgaicodemother.dto.ChatToGenCodeDTO();
        dto.setAppId(1L);
        dto.setMessage("   ");
        com.cg.cgaicodemother.dto.VisualSelectionDTO sel = new com.cg.cgaicodemother.dto.VisualSelectionDTO();
        sel.setTag("h3");
        dto.setVisualSelection(sel);
        InvocationTargetException ex = assertThrows(InvocationTargetException.class, () -> m.invoke(facade, dto, false));
        BusinessException be = assertInstanceOf(BusinessException.class, ex.getCause());
        assertEquals(ErrorCode.PARAMS_ERROR.getCode(), be.getCode());
        assertEquals("请填写修改需求", be.getMessage());
    }

    @Test
    void blankTagRejected() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> invokeNormalize(false, "{\"tag\":\"   \",\"text\":\"标题\"}"));
        assertEquals(ErrorCode.PARAMS_ERROR.getCode(), e.getCode());
        assertEquals("选中元素信息不合法", e.getMessage());
    }

    @Test
    void overlongTextRejected() {
        String longText = "x".repeat(121);
        BusinessException e = assertThrows(BusinessException.class,
                () -> invokeNormalize(false, "{\"tag\":\"h3\",\"text\":\"" + longText + "\"}"));
        assertEquals(ErrorCode.PARAMS_ERROR.getCode(), e.getCode());
        assertEquals("选中元素信息不合法", e.getMessage());
    }

    @Test
    void totalJsonOverLimitRejected() {
        // 各字段均不超单字段上限，但拼接后的 JSON 超过 2048 字符 → 拒绝
        StringBuilder sb = new StringBuilder();
        sb.append("{\"tag\":\"div\",\"text\":\"").append("t".repeat(120)).append("\",");
        sb.append("\"id\":\"").append("i".repeat(64)).append("\",");
        sb.append("\"path\":\"").append("p".repeat(240)).append("\",");
        sb.append("\"route\":\"").append("r".repeat(160)).append("\",");
        sb.append("\"pageTitle\":\"").append("p".repeat(60)).append("\",");
        sb.append("\"classes\":[");
        for (int j = 0; j < 10; j++) {
            if (j > 0) {
                sb.append(',');
            }
            sb.append('"').append("c".repeat(32)).append('"');
        }
        sb.append("],\"attrs\":{");
        String[] keys = {"aria-label", "placeholder", "title", "alt", "name", "type", "role", "href"};
        for (int j = 0; j < keys.length; j++) {
            if (j > 0) {
                sb.append(',');
            }
            sb.append('"').append(keys[j]).append("\":\"").append("v".repeat(120)).append('"');
        }
        sb.append("}}");
        assertTrue(sb.length() > 2048);
        BusinessException e = assertThrows(BusinessException.class,
                () -> invokeNormalize(false, sb.toString()));
        assertEquals(ErrorCode.PARAMS_ERROR.getCode(), e.getCode());
        assertEquals("选中元素信息不合法", e.getMessage());
    }

    @Test
    void validSelectionReturnsNormalized() throws Exception {
        Object result = invokeNormalize(false, "{\"tag\":\"  H3 \",\"text\":\"  活动   策划 \"}");
        assertTrue(result instanceof com.cg.cgaicodemother.dto.VisualSelectionDTO);
        com.cg.cgaicodemother.dto.VisualSelectionDTO sel =
                (com.cg.cgaicodemother.dto.VisualSelectionDTO) result;
        assertEquals("h3", sel.getTag());
        assertEquals("活动 策划", sel.getText());
    }
}
