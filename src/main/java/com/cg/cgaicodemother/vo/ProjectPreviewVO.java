package com.cg.cgaicodemother.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 工程项目构建产物预览地址 VO（方案 18 5.2.2）。
 */
@Data
public class ProjectPreviewVO implements Serializable {

    /** 预览地址：{preview.public-base-url}/p/{appId}/{token}/（短时签名，绑定 buildTime） */
    private String previewUrl;

    /** token 过期时间（epoch 秒） */
    private Long expiresAt;

    public ProjectPreviewVO() {
    }

    public ProjectPreviewVO(String previewUrl, Long expiresAt) {
        this.previewUrl = previewUrl;
        this.expiresAt = expiresAt;
    }
}
