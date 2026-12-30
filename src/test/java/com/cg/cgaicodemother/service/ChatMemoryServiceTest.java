package com.cg.cgaicodemother.service;

import com.cg.cgaicodemother.entity.ChatMessage;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ChatMemoryService 装配算法单元测试（不依赖 Spring 与数据库）
 */
class ChatMemoryServiceTest {

    private static ChatMessage msg(long id, String role, String content) {
        ChatMessage m = new ChatMessage();
        m.setId(id);
        m.setAppId(1L);
        m.setRole(role);
        m.setContent(content);
        m.setStatus("SUCCESS");
        return m;
    }

    private static Map<Long, ChatMessage> usersOf(ChatMessage... users) {
        Map<Long, ChatMessage> map = new HashMap<>();
        // 约定：user.id = assistant.id - 1，便于测试直接按 assistant 查找
        for (ChatMessage user : users) {
            map.put(user.getId() + 1, user);
        }
        return map;
    }

    @Test
    void emptyAssistants_returnsEmpty() {
        assertEquals("", ChatMemoryService.assemble(List.of(), Map.of(), 4000));
    }

    @Test
    void multiRounds_numberedChronologically_oldestFirst() {
        // 倒序传入（新 → 旧）：第 3 轮 id=6/5，第 2 轮 id=4/3，第 1 轮 id=2/1
        ChatMessage a3 = msg(6, "assistant", "AI3");
        ChatMessage a2 = msg(4, "assistant", "AI2");
        ChatMessage a1 = msg(2, "assistant", "AI1");
        Map<Long, ChatMessage> users = usersOf(
                msg(5, "user", "U3"),
                msg(3, "user", "U2"),
                msg(1, "user", "U1"));
        String memory = ChatMemoryService.assemble(List.of(a3, a2, a1), users, 4000);
        String expected = "第 1 轮 用户：U1\n第 1 轮 AI：AI1\n"
                + "第 2 轮 用户：U2\n第 2 轮 AI：AI2\n"
                + "第 3 轮 用户：U3\n第 3 轮 AI：AI3";
        assertEquals(expected, memory);
    }

    @Test
    void overBudget_truncatesOldest_keepsNewest() {
        // 每轮 10 字符（user 5 + ai 5），预算 15：只应保留最新 1 轮
        ChatMessage a2 = msg(4, "assistant", "BBBBB");
        ChatMessage a1 = msg(2, "assistant", "AAAAA");
        Map<Long, ChatMessage> users = usersOf(
                msg(3, "user", "uuuuu"),
                msg(1, "user", "xxxxx"));
        String memory = ChatMemoryService.assemble(List.of(a2, a1), users, 15);
        assertEquals("第 1 轮 用户：uuuuu\n第 1 轮 AI：BBBBB", memory);
    }

    @Test
    void singleRoundExceedingBudget_stillKept() {
        ChatMessage a1 = msg(2, "assistant", "0123456789");
        Map<Long, ChatMessage> users = usersOf(msg(1, "user", "0123456789"));
        String memory = ChatMemoryService.assemble(List.of(a1), users, 5);
        assertTrue(memory.contains("第 1 轮 用户：0123456789"));
        assertTrue(memory.contains("第 1 轮 AI：0123456789"));
    }

    @Test
    void visualSelection_appendsShortLabelToUserText() {
        ChatMessage a1 = msg(2, "assistant", "已改好");
        ChatMessage u1 = msg(1, "user", "把标题改成红色");
        u1.setVisualSelection("{\"tag\":\"h3\",\"text\":\"活动策划\"}");
        String memory = ChatMemoryService.assemble(List.of(a1), usersOf(u1), 4000);
        assertEquals("第 1 轮 用户：把标题改成红色（选中页面元素：h3「活动策划」）\n第 1 轮 AI：已改好", memory);
    }

    @Test
    void visualSelection_invalidJsonIgnoredWithoutBreakingMemory() {
        ChatMessage a1 = msg(2, "assistant", "已改好");
        ChatMessage u1 = msg(1, "user", "改一下");
        u1.setVisualSelection("{bad-json");
        String memory = ChatMemoryService.assemble(List.of(a1), usersOf(u1), 4000);
        assertEquals("第 1 轮 用户：改一下\n第 1 轮 AI：已改好", memory);
    }

    @Test
    void missingUserRow_skipped() {
        ChatMessage a2 = msg(4, "assistant", "AI2");
        ChatMessage a1 = msg(2, "assistant", "AI1");
        Map<Long, ChatMessage> users = usersOf(msg(1, "user", "U1"));
        String memory = ChatMemoryService.assemble(List.of(a2, a1), users, 4000);
        assertEquals("第 1 轮 用户：U1\n第 1 轮 AI：AI1", memory);
        assertFalse(memory.contains("AI2"));
    }
}
