package com.cg.cgaicodemother.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 应用列表 VO（不含代码）
 */
@Data
public class AppVO implements Serializable {

    private Long id;

    private String appName;

    /** 生成模式：single / multi */
    private String generateMode;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
