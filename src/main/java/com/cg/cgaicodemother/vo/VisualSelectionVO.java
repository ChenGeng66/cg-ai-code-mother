package com.cg.cgaicodemother.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * 可视化修改：选中元素摘要出参（历史消息 / 管理端只读展示）。
 */
@Data
public class VisualSelectionVO implements Serializable {

    private String tag;
    private String text;
    private String id;
    private List<String> classes;
    private Map<String, String> attrs;
    private String path;
    private String route;
    private String pageTitle;
}
