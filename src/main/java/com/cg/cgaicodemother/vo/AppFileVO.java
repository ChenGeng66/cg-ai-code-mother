package com.cg.cgaicodemother.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 应用源码文件
 */
@Data
public class AppFileVO implements Serializable {

    /** 文件名（index.html / style.css / script.js） */
    private String path;

    /** 完整文件源码 */
    private String content;

    public AppFileVO() {
    }

    public AppFileVO(String path, String content) {
        this.path = path;
        this.content = content;
    }
}
