package com.cg.cgaicodemother.utils;

import cn.hutool.core.util.StrUtil;
import com.cg.cgaicodemother.dto.VisualSelectionDTO;
import com.cg.cgaicodemother.vo.VisualSelectionVO;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 选中元素摘要的 JSON 序列化 / 解析（方案 21 4.2）。
 *
 * <p>解析容错：失败 / 空白返回 null，不阻塞历史加载；解析后做字段裁剪与长度防御，
 * 避免脏数据直接回显到前端或进入记忆。
 */
public final class VisualSelectionJsonUtils {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private VisualSelectionJsonUtils() {
    }

    /** 归一化后的 DTO 序列化为 JSON 字符串；null 返回 null */
    public static String toJson(VisualSelectionDTO dto) {
        if (dto == null) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(dto);
        } catch (Exception e) {
            return null;
        }
    }

    /** 解析历史消息中的摘要 JSON；失败 / 空白返回 null */
    public static VisualSelectionVO parse(String json) {
        if (StrUtil.isBlank(json)) {
            return null;
        }
        try {
            VisualSelectionDTO raw = MAPPER.readValue(json, VisualSelectionDTO.class);
            if (raw == null) {
                return null;
            }
            VisualSelectionDTO n = raw.normalize();
            VisualSelectionVO vo = new VisualSelectionVO();
            vo.setTag(cut(n.getTag(), VisualSelectionDTO.MAX_TAG));
            vo.setText(cut(n.getText(), VisualSelectionDTO.MAX_TEXT));
            vo.setId(cut(n.getId(), VisualSelectionDTO.MAX_ID));
            if (n.getClasses() != null && !n.getClasses().isEmpty()) {
                List<String> classes = new ArrayList<>();
                for (String c : n.getClasses()) {
                    if (classes.size() >= VisualSelectionDTO.MAX_CLASSES) {
                        break;
                    }
                    classes.add(cut(c, VisualSelectionDTO.MAX_CLASS_LENGTH));
                }
                vo.setClasses(classes);
            }
            if (n.getAttrs() != null && !n.getAttrs().isEmpty()) {
                Map<String, String> attrs = new LinkedHashMap<>();
                for (Map.Entry<String, String> entry : n.getAttrs().entrySet()) {
                    if (attrs.size() >= VisualSelectionDTO.MAX_ATTRS) {
                        break;
                    }
                    if (!VisualSelectionDTO.ATTR_WHITELIST.contains(entry.getKey())) {
                        continue;
                    }
                    attrs.put(entry.getKey(), cut(entry.getValue(), VisualSelectionDTO.MAX_ATTR_VALUE));
                }
                if (!attrs.isEmpty()) {
                    vo.setAttrs(attrs);
                }
            }
            vo.setPath(cut(n.getPath(), VisualSelectionDTO.MAX_PATH));
            vo.setRoute(cut(n.getRoute(), VisualSelectionDTO.MAX_ROUTE));
            vo.setPageTitle(cut(n.getPageTitle(), VisualSelectionDTO.MAX_PAGE_TITLE));
            if (StrUtil.isBlank(vo.getTag())) {
                vo.setTag("element");
            }
            return vo;
        } catch (Exception e) {
            return null;
        }
    }

    private static String cut(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() > max ? s.substring(0, max) : s;
    }
}
