package com.cg.cgaicodemother.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 工程项目构建状态 VO（方案 18 7.2）。
 */
@Data
public class BuildVO implements Serializable {

    /** NOT_BUILT / BUILDING / SUCCESS / FAILED */
    private String buildStatus;

    /** 最近一次构建结束时间（成功或失败） */
    private LocalDateTime buildTime;

    /** 构建失败原因摘要（仅 FAILED 时有值） */
    private String buildError;

    public BuildVO() {
    }

    public BuildVO(String buildStatus, LocalDateTime buildTime, String buildError) {
        this.buildStatus = buildStatus;
        this.buildTime = buildTime;
        this.buildError = buildError;
    }
}
