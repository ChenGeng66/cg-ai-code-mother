package com.cg.cgaicodemother.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 我的作品统计（当前登录用户，isDelete=0）。
 */
@Data
public class MyAppStatsVO implements Serializable {

    /** 作品总数 */
    private Long total;
    /** 已上线（deployStatus=DEPLOYED）数量 */
    private Long deployed;
    /** 未上线数量（total - deployed） */
    private Long notDeployed;

    public MyAppStatsVO() {
    }

    public MyAppStatsVO(Long total, Long deployed, Long notDeployed) {
        this.total = total;
        this.deployed = deployed;
        this.notDeployed = notDeployed;
    }
}
