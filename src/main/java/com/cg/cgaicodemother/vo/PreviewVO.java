package com.cg.cgaicodemother.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 预览 VO：内联后的完整单文件 HTML，供 iframe srcdoc 渲染
 */
@Data
public class PreviewVO implements Serializable {

    /** 内联 css/js 后的完整 HTML */
    private String html;

    public PreviewVO() {
    }

    public PreviewVO(String html) {
        this.html = html;
    }
}
