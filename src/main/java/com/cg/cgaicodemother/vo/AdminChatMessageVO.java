package com.cg.cgaicodemother.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 管理端对话消息 VO（全局消息列表用，回填应用名与创建者信息）
 */
@Data
public class AdminChatMessageVO implements Serializable {

    private Long id;
    private Long appId;
    /** 所属应用名称 */
    private String appName;
    /** 所属应用创建者 id */
    private Long ownerUserId;
    /** 创建者账号 */
    private String ownerAccount;
    /** 创建者昵称 */
    private String ownerName;
    /** 角色：user / assistant */
    private String role;
    private String content;
    /** 消息状态：GENERATING / SUCCESS / FAILED */
    private String status;
    private LocalDateTime createTime;
}
