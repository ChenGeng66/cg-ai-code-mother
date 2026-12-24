package com.cg.cgaicodemother.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 应用部署状态视图对象（方案 10 第 6.3 节）。
 *
 * <p>deployUrl 仅在 DEPLOYED 时由 deploy.public-base-url + deployKey 运行时拼出，不入库。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DeployVO implements Serializable {

    /** 部署状态：NOT_DEPLOYED / DEPLOYING / DEPLOYED / FAILED */
    private String deployStatus;

    /** 部署访问链接（仅 DEPLOYED 时有值） */
    private String deployUrl;

    /** 部署时间（仅 DEPLOYED 时有值） */
    private LocalDateTime deployedTime;
}
