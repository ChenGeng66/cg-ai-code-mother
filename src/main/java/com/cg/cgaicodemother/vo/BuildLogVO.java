package com.cg.cgaicodemother.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 构建日志增量读取 VO（方案 18 4.5）。
 */
@Data
public class BuildLogVO implements Serializable {

    /** 本次返回的日志增量内容（从 offset 到末尾，单次上限 64KB） */
    private String content;

    /** 下次请求应回传的字符偏移 */
    private long nextOffset;

    /** 构建是否已结束（buildStatus != BUILDING） */
    private boolean finished;

    public BuildLogVO() {
    }

    public BuildLogVO(String content, long nextOffset, boolean finished) {
        this.content = content;
        this.nextOffset = nextOffset;
        this.finished = finished;
    }
}
