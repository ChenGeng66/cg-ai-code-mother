package com.cg.cgaicodemother.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 对话历史游标分页响应
 *
 * <p>list 按时间正序（旧 → 新）；hasMore 表示是否还有更早历史；
 * nextCursor 为本页最早一条消息 id（无更多时为 null），前端下次向前加载时作为 lastId 传入。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChatHistoryVO implements Serializable {

    /** 本页消息（时间正序） */
    private List<ChatMessageVO> list;

    /** 是否还有更早的历史消息 */
    private boolean hasMore;

    /** 下一次向前加载的游标（本页最早一条消息 id）；无更多为 null */
    private Long nextCursor;
}
