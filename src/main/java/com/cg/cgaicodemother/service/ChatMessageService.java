package com.cg.cgaicodemother.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cg.cgaicodemother.entity.ChatMessage;
import com.cg.cgaicodemother.mapper.ChatMessageMapper;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 应用对话消息服务（方案 08 第六章）：每轮生成成功后追加 user + assistant 两条，
 * 按 id 正序返回供对话页展示历史。
 */
@Service
public class ChatMessageService {

    private final ChatMessageMapper chatMessageMapper;

    public ChatMessageService(ChatMessageMapper chatMessageMapper) {
        this.chatMessageMapper = chatMessageMapper;
    }

    /** 落库一轮对话：user 原文 + assistant 生成摘要 */
    public void recordPair(Long appId, String userMessage, String assistantSummary) {
        insert(appId, "user", userMessage);
        insert(appId, "assistant", assistantSummary == null ? "" : assistantSummary);
    }

    /** 按 appId 查历史，id 正序 */
    public List<ChatMessage> listByApp(Long appId) {
        return chatMessageMapper.selectList(new LambdaQueryWrapper<ChatMessage>()
                .eq(ChatMessage::getAppId, appId)
                .orderByAsc(ChatMessage::getId));
    }

    /** 删除某应用的全部对话记录（删除应用时联动） */
    public void deleteByApp(Long appId) {
        chatMessageMapper.delete(new LambdaQueryWrapper<ChatMessage>()
                .eq(ChatMessage::getAppId, appId));
    }

    private void insert(Long appId, String role, String content) {
        ChatMessage message = new ChatMessage();
        message.setAppId(appId);
        message.setRole(role);
        message.setContent(content);
        chatMessageMapper.insert(message);
    }
}
