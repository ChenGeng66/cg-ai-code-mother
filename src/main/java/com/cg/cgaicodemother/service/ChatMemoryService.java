package com.cg.cgaicodemother.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cg.cgaicodemother.entity.ChatMessage;
import com.cg.cgaicodemother.enums.ChatMessageStatusEnum;
import com.cg.cgaicodemother.mapper.ChatMessageMapper;
import com.cg.cgaicodemother.service.visual.VisualSelectionPromptBuilder;
import com.cg.cgaicodemother.utils.VisualSelectionJsonUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 对话记忆服务（对话历史模块方案 15 第五章）：MySQL chat_message 即持久化记忆源。
 *
 * <p>继续修改时装配该应用最近若干成功轮次（user 需求原文 + assistant 成功摘要），
 * 从最近向前累加并按总字符预算截断（至少保留最近 1 轮）。失败 / 生成中 / 当前轮不进入记忆。
 */
@Service
public class ChatMemoryService {

    /** 无历史成功轮次时提示词中的占位文案 */
    public static final String NO_MEMORY_PLACEHOLDER = "（暂无历史对话）";

    private final ChatMessageMapper chatMessageMapper;
    /** 最多纳入的最近成功轮次数 */
    private final int maxRounds;
    /** 记忆总字符预算（user 需求 + assistant 摘要） */
    private final int maxChars;

    public ChatMemoryService(ChatMessageMapper chatMessageMapper,
                             @Value("${chat.memory.max-rounds:10}") int maxRounds,
                             @Value("${chat.memory.max-chars:4000}") int maxChars) {
        this.chatMessageMapper = chatMessageMapper;
        this.maxRounds = maxRounds;
        this.maxChars = maxChars;
    }

    /**
     * 装配某应用的对话记忆文本；无成功历史时返回空串（调用方转占位文案）。
     * 需在 startTurn 之前调用，当前轮尚未落库 / 尚未成功，不会进入记忆。
     */
    public String buildMemory(Long appId) {
        List<ChatMessage> assistants = chatMessageMapper.selectList(new LambdaQueryWrapper<ChatMessage>()
                .eq(ChatMessage::getAppId, appId)
                .eq(ChatMessage::getRole, ChatMessageService.ROLE_ASSISTANT)
                .eq(ChatMessage::getStatus, ChatMessageStatusEnum.SUCCESS.getCode())
                .orderByDesc(ChatMessage::getId)
                .last("LIMIT " + Math.max(1, maxRounds)));
        if (assistants.isEmpty()) {
            return "";
        }
        // 同应用生成串行，user 与 assistant 严格相邻；按 assistantId 找最近一条更早的 user
        Map<Long, ChatMessage> userByAssistantId = new HashMap<>();
        for (ChatMessage assistant : assistants) {
            ChatMessage user = chatMessageMapper.selectOne(new LambdaQueryWrapper<ChatMessage>()
                    .eq(ChatMessage::getAppId, appId)
                    .eq(ChatMessage::getRole, ChatMessageService.ROLE_USER)
                    .lt(ChatMessage::getId, assistant.getId())
                    .orderByDesc(ChatMessage::getId)
                    .last("LIMIT 1"));
            if (user != null) {
                userByAssistantId.put(assistant.getId(), user);
            }
        }
        return assemble(assistants, userByAssistantId, maxChars);
    }

    /**
     * 纯函数装配（便于单测）：
     *
     * @param assistantsDesc      最近的 assistant 成功消息，按 id 倒序（新 → 旧）
     * @param userByAssistantId   每个 assistantId 对应的同轮 user 消息
     * @param maxChars            总字符预算（至少保留最近 1 轮）
     * @return 旧 → 新编号的「第 n 轮 用户 / AI」文本；无有效轮次返回空串
     */
    static String assemble(List<ChatMessage> assistantsDesc,
                           Map<Long, ChatMessage> userByAssistantId,
                           int maxChars) {
        List<Round> roundsNewestFirst = new ArrayList<>();
        int totalChars = 0;
        for (ChatMessage assistant : assistantsDesc) {
            ChatMessage user = userByAssistantId.get(assistant.getId());
            if (user == null) {
                // 脏数据（缺同轮 user）：跳过，不纳入记忆
                continue;
            }
            String userText = withSelectionSuffix(user);
            String aiText = safeContent(assistant.getContent());
            int roundChars = userText.length() + aiText.length();
            if (!roundsNewestFirst.isEmpty() && totalChars + roundChars > maxChars) {
                break;
            }
            totalChars += roundChars;
            roundsNewestFirst.add(new Round(userText, aiText));
        }
        if (roundsNewestFirst.isEmpty()) {
            return "";
        }
        List<Round> rounds = new ArrayList<>(roundsNewestFirst);
        Collections.reverse(rounds);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rounds.size(); i++) {
            int no = i + 1;
            Round round = rounds.get(i);
            if (i > 0) {
                sb.append('\n');
            }
            sb.append("第 ").append(no).append(" 轮 用户：").append(round.userText()).append('\n');
            sb.append("第 ").append(no).append(" 轮 AI：").append(round.aiText());
        }
        return sb.toString();
    }

    /** 用户原文：带选中元素摘要时追加短标签，帮助后续轮次理解上一轮改的是哪个元素 */
    private static String withSelectionSuffix(ChatMessage user) {
        String text = safeContent(user.getContent());
        String label = VisualSelectionPromptBuilder.shortLabel(
                VisualSelectionJsonUtils.parse(user.getVisualSelection()));
        if (label == null || label.isEmpty()) {
            return text;
        }
        return text + "（选中页面元素：" + label + "）";
    }

    private static String safeContent(String content) {
        return content == null ? "" : content;
    }

    private record Round(String userText, String aiText) {
    }
}
