package com.cg.cgaicodemother.utils;

import com.cg.cgaicodemother.vo.ToolCallVO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;

/**
 * 工具调用轨迹 JSON 序列化/反序列化工具（chat_message.toolCalls）。
 *
 * <p>使用独立的静态 ObjectMapper（仅处理简单 POJO 列表），解析失败时返回 null，不影响历史查询主流程。
 */
public final class ToolCallJsonUtils {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ToolCallJsonUtils() {
    }

    /** 轨迹列表 → JSON 字符串；空列表返回 null（原生应用 / 无工具调用统一为 null） */
    public static String toJson(List<ToolCallVO> trace) {
        if (trace == null || trace.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(trace);
        } catch (Exception e) {
            return null;
        }
    }

    /** JSON 字符串 → 轨迹列表；空白或解析失败返回 null */
    public static List<ToolCallVO> parse(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            List<ToolCallVO> list = MAPPER.readValue(json, new TypeReference<List<ToolCallVO>>() {
            });
            return list == null || list.isEmpty() ? null : list;
        } catch (Exception e) {
            return null;
        }
    }
}
