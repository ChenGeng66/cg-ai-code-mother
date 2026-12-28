package com.cg.cgaicodemother.vo;

import com.cg.cgaicodemother.entity.ChatMessage;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 应用对话消息 VO（用户端 / 管理端历史共用）
 */
@Data
public class ChatMessageVO implements Serializable {

    private Long id;
    private Long appId;
    /** 角色：user / assistant */
    private String role;
    private String content;
    /** 消息状态：user 固定 SUCCESS；assistant：GENERATING / SUCCESS / FAILED */
    private String status;
    private LocalDateTime createTime;

    public static ChatMessageVO from(ChatMessage message) {
        ChatMessageVO vo = new ChatMessageVO();
        vo.setId(message.getId());
        vo.setAppId(message.getAppId());
        vo.setRole(message.getRole());
        vo.setContent(message.getContent());
        vo.setStatus(message.getStatus());
        vo.setCreateTime(message.getCreateTime());
        return vo;
    }
}
