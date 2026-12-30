package com.cg.cgaicodemother.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cg.cgaicodemother.entity.ChatMessage;
import com.cg.cgaicodemother.enums.ChatMessageStatusEnum;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.exception.ThrowUtils;
import com.cg.cgaicodemother.mapper.ChatMessageMapper;
import com.cg.cgaicodemother.vo.ChatHistoryVO;
import com.cg.cgaicodemother.vo.ChatMessageVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 应用对话消息服务（对话历史模块方案 15 第三、四章）。
 *
 * <p>两阶段占位落库：受理时同事务写 user(SUCCESS) + assistant(GENERATING)；
 * 结束时按 id 条件更新 assistant 为 SUCCESS（摘要）或 FAILED（可读错误信息）。
 * 查询采用自增 id 游标分页，并在读取路径懒收口超时的 GENERATING 占位。
 */
@Slf4j
@Service
public class ChatMessageService {

    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";
    /** 每页默认条数 */
    public static final int DEFAULT_PAGE_SIZE = 10;
    /** 每页最大条数 */
    public static final int MAX_PAGE_SIZE = 50;

    private final ChatMessageMapper chatMessageMapper;
    /** 僵尸 GENERATING 判定阈值（秒）：生成超时上限 + 缓冲，避免误判正常生成 */
    private final long staleSeconds;

    public ChatMessageService(ChatMessageMapper chatMessageMapper,
                              @Value("${ai.timeout-seconds:300}") long timeoutSeconds,
                              @Value("${ai.retry:2}") int maxRetry) {
        this.chatMessageMapper = chatMessageMapper;
        this.staleSeconds = timeoutSeconds * (maxRetry + 1) + 30 + 60;
    }

    /**
     * 受理一轮对话：同事务写入 user + assistant(GENERATING 占位)。
     *
     * @param appId       应用 id
     * @param requirement 本轮实际需求（首轮 initPrompt 兜底后）
     * @return 两条消息的真实 id
     */
    @Transactional(rollbackFor = Exception.class)
    public TurnMessages startTurn(Long appId, String requirement) {
        return startTurn(appId, requirement, null);
    }

    /**
     * 受理一轮对话（带选中元素摘要）：同事务写入 user + assistant(GENERATING 占位)。
     *
     * @param visualSelectionJson user 消息的选中元素摘要 JSON（普通文字修改传 null）
     */
    @Transactional(rollbackFor = Exception.class)
    public TurnMessages startTurn(Long appId, String requirement, String visualSelectionJson) {
        ChatMessage user = new ChatMessage();
        user.setAppId(appId);
        user.setRole(ROLE_USER);
        user.setContent(requirement == null ? "" : requirement);
        user.setVisualSelection(visualSelectionJson);
        user.setStatus(ChatMessageStatusEnum.SUCCESS.getCode());
        chatMessageMapper.insert(user);

        ChatMessage assistant = new ChatMessage();
        assistant.setAppId(appId);
        assistant.setRole(ROLE_ASSISTANT);
        assistant.setContent("");
        assistant.setStatus(ChatMessageStatusEnum.GENERATING.getCode());
        chatMessageMapper.insert(assistant);
        return new TurnMessages(user.getId(), assistant.getId());
    }

    /**
     * 生成成功收口：assistant 占位条件更新为 SUCCESS + 摘要（不写工具轨迹，原生应用使用）
     */
    public void finishTurnSuccess(Long assistantMessageId, String summary) {
        finishTurnSuccess(assistantMessageId, summary, null);
    }

    /**
     * 生成成功收口（带工具调用轨迹）：assistant 占位条件更新为 SUCCESS + 摘要 + 轨迹 JSON
     *
     * @param toolCallsJson 工具调用轨迹 JSON（原生应用 / 无轨迹传 null）
     */
    public void finishTurnSuccess(Long assistantMessageId, String summary, String toolCallsJson) {
        if (assistantMessageId == null) {
            return;
        }
        chatMessageMapper.finishGeneratingWithTrace(assistantMessageId,
                ChatMessageStatusEnum.SUCCESS.getCode(), summary == null ? "" : summary, toolCallsJson);
    }

    /**
     * 生成失败收口：assistant 占位条件更新为 FAILED + 可读错误文案（不写工具轨迹，原生应用使用）
     */
    public void finishTurnFailed(Long assistantMessageId, String errorText) {
        finishTurnFailed(assistantMessageId, errorText, null);
    }

    /**
     * 生成失败收口（带工具调用轨迹）：保留失败前已发生的部分轨迹，便于排障与回看
     *
     * @param toolCallsJson 已发生轨迹 JSON（可空）
     */
    public void finishTurnFailed(Long assistantMessageId, String errorText, String toolCallsJson) {
        if (assistantMessageId == null) {
            return;
        }
        chatMessageMapper.finishGeneratingWithTrace(assistantMessageId,
                ChatMessageStatusEnum.FAILED.getCode(), errorText == null ? "" : errorText, toolCallsJson);
    }

    /**
     * 游标分页查询某应用对话历史：按 id 倒序取 size+1 条判 hasMore，返回前反转为时间正序。
     *
     * @param appId  应用 id
     * @param lastId 游标（已加载最早一条消息 id）；不传 = 最新一页
     * @param size   每页条数，默认 10，范围 1~50
     * @return 历史分页结果
     */
    public ChatHistoryVO listPage(Long appId, Long lastId, Integer size) {
        int pageSize = size == null ? DEFAULT_PAGE_SIZE : size;
        ThrowUtils.throwIf(pageSize < 1 || pageSize > MAX_PAGE_SIZE,
                ErrorCode.PARAMS_ERROR, "每页条数须为 1~" + MAX_PAGE_SIZE);
        ThrowUtils.throwIf(lastId != null && lastId <= 0, ErrorCode.PARAMS_ERROR, "游标必须大于 0");

        LambdaQueryWrapper<ChatMessage> qw = new LambdaQueryWrapper<ChatMessage>()
                .eq(ChatMessage::getAppId, appId)
                .lt(lastId != null, ChatMessage::getId, lastId)
                .orderByDesc(ChatMessage::getId)
                .last("LIMIT " + (pageSize + 1));
        List<ChatMessage> rows = new ArrayList<>(chatMessageMapper.selectList(qw));

        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = new ArrayList<>(rows.subList(0, pageSize));
        }
        collapseStale(rows);
        Collections.reverse(rows);

        List<ChatMessageVO> list = rows.stream().map(ChatMessageVO::from).toList();
        Long nextCursor = hasMore && !list.isEmpty() ? list.get(0).getId() : null;
        return new ChatHistoryVO(list, hasMore, nextCursor);
    }

    /**
     * 僵尸 GENERATING 懒收口：status=GENERATING 且创建时间早于阈值的消息，条件更新为 FAILED。
     * 读取路径（用户端 / 管理端 / 记忆装配无需调用）调用，不新增定时任务。
     */
    public void collapseStale(List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return;
        }
        LocalDateTime threshold = LocalDateTime.now().minusSeconds(staleSeconds);
        for (ChatMessage message : messages) {
            if (ChatMessageStatusEnum.GENERATING.getCode().equals(message.getStatus())
                    && message.getCreateTime() != null
                    && message.getCreateTime().isBefore(threshold)) {
                int rows = chatMessageMapper.finishGenerating(message.getId(),
                        ChatMessageStatusEnum.FAILED.getCode(),
                        ChatMessageStatusEnum.INTERRUPTED_TEXT);
                message.setStatus(ChatMessageStatusEnum.FAILED.getCode());
                message.setContent(ChatMessageStatusEnum.INTERRUPTED_TEXT);
                if (rows > 0) {
                    log.info("僵尸 GENERATING 消息已收口为 FAILED, messageId={}", message.getId());
                }
            }
        }
    }

    /** 删除某应用的全部对话记录（删除应用时联动，历史与记忆源一并清除） */
    public void deleteByApp(Long appId) {
        chatMessageMapper.delete(new LambdaQueryWrapper<ChatMessage>()
                .eq(ChatMessage::getAppId, appId));
    }

    /** 一轮对话的两条消息 id */
    public record TurnMessages(Long userMessageId, Long assistantMessageId) {
    }
}
