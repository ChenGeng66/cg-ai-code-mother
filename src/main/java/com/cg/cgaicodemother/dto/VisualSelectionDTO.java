package com.cg.cgaicodemother.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 可视化修改：用户选中的页面元素摘要（方案 21 3.4 / 4.3）。
 *
 * <p>作为 {@code POST /app/chat/gen-code} 的可选字段传入；未传 / null 表示普通文字修改。
 * 字段均来自页面内容，属于不可信输入：Bean Validation 做字段上限校验，
 * {@link #normalize()} 去空白 / 合并连续空白 / 过滤非白名单属性，提示词只使用归一化后的结果。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class VisualSelectionDTO implements Serializable {

    /** 标签最大长度 */
    public static final int MAX_TAG = 32;
    /** 文本最大长度 */
    public static final int MAX_TEXT = 120;
    /** id 最大长度 */
    public static final int MAX_ID = 64;
    /** class 数量上限 */
    public static final int MAX_CLASSES = 10;
    /** 单个 class 最大长度 */
    public static final int MAX_CLASS_LENGTH = 32;
    /** 属性数量上限 */
    public static final int MAX_ATTRS = 10;
    /** 单个属性值最大长度 */
    public static final int MAX_ATTR_VALUE = 120;
    /** 路径最大长度 */
    public static final int MAX_PATH = 240;
    /** 路由最大长度 */
    public static final int MAX_ROUTE = 160;
    /** 页面标题最大长度 */
    public static final int MAX_PAGE_TITLE = 60;
    /** 摘要 JSON 总长上限（字符） */
    public static final int MAX_TOTAL_JSON = 2048;

    /** 允许透传的页面属性白名单 */
    public static final Set<String> ATTR_WHITELIST = Set.of(
            "aria-label", "placeholder", "title", "alt", "name", "type", "role", "href");

    /** 元素标签名，如 h3 / button */
    @Size(max = MAX_TAG, message = "选中元素标签过长")
    private String tag;

    /** 元素文本摘要 */
    @Size(max = MAX_TEXT, message = "选中元素文本过长")
    private String text;

    /** 元素 id */
    @Size(max = MAX_ID, message = "选中元素标识过长")
    private String id;

    /** 元素 class 列表 */
    @Size(max = MAX_CLASSES, message = "选中元素类名过多")
    private List<@Size(max = MAX_CLASS_LENGTH, message = "选中元素类名过长") String> classes;

    /** 白名单内的元素属性 */
    @Size(max = MAX_ATTRS, message = "选中元素属性过多")
    private Map<String, String> attrs;

    /** 页面层级路径 */
    @Size(max = MAX_PATH, message = "选中元素路径过长")
    private String path;

    /** 仅 location.hash；不采集 pathname / search */
    @Size(max = MAX_ROUTE, message = "选中元素路由过长")
    private String route;

    /** 页面标题 */
    @Size(max = MAX_PAGE_TITLE, message = "页面标题过长")
    private String pageTitle;

    /**
     * 归一化：去首尾空白、合并连续空白、过滤空白项与非白名单属性；返回新对象，不修改原值。
     * 不做截断（超限由校验层拒绝）。
     */
    public VisualSelectionDTO normalize() {
        VisualSelectionDTO n = new VisualSelectionDTO();
        n.setTag(norm(tag).toLowerCase(Locale.ROOT));
        n.setText(norm(text));
        n.setId(norm(id));
        if (classes != null) {
            List<String> list = new ArrayList<>();
            for (String c : classes) {
                if (list.size() >= MAX_CLASSES) {
                    break;
                }
                String v = norm(c);
                if (!v.isEmpty()) {
                    list.add(v);
                }
            }
            if (!list.isEmpty()) {
                n.setClasses(list);
            }
        }
        if (attrs != null) {
            Map<String, String> map = new LinkedHashMap<>();
            for (Map.Entry<String, String> entry : attrs.entrySet()) {
                if (map.size() >= MAX_ATTRS) {
                    break;
                }
                String key = entry.getKey();
                if (key == null || !ATTR_WHITELIST.contains(key)) {
                    continue;
                }
                String value = norm(entry.getValue());
                if (!value.isEmpty()) {
                    map.put(key, value);
                }
            }
            if (!map.isEmpty()) {
                n.setAttrs(map);
            }
        }
        n.setPath(norm(path));
        n.setRoute(norm(route));
        n.setPageTitle(norm(pageTitle));
        return n;
    }

    /** 空白归一：null → ""，合并连续空白并去首尾 */
    public static String norm(String s) {
        if (s == null) {
            return "";
        }
        return s.replaceAll("\\s+", " ").trim();
    }
}
