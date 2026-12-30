package com.cg.cgaicodemother.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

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
    /** 工具调用轨迹（仅工程项目生成使用；原生应用为 null） */
    private List<ToolCallVO> toolCalls;
    /** 选中元素摘要（仅 user 消息可能非空；管理端只读展示） */
    private VisualSelectionVO visualSelection;
    private LocalDateTime createTime;
}
