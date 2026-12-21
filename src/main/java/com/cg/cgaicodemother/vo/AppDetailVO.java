package com.cg.cgaicodemother.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 应用详情 VO（含源码）
 */
@Data
public class AppDetailVO implements Serializable {

    private Long id;

    private String appName;

    private String generateMode;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    /** 源码文件列表 */
    private List<AppFileVO> files;
}
