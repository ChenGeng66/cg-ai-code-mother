package com.cg.cgaicodemother.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cg.cgaicodemother.entity.ChatMessage;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 应用对话消息表 Mapper
 */
public interface ChatMessageMapper extends BaseMapper<ChatMessage> {

    /**
     * 结束生成占位：仅当当前状态仍为 GENERATING 时条件更新为 SUCCESS / FAILED，
     * 保证成功、失败、僵尸懒收口先到先得，不会互相覆盖。
     *
     * @param id      消息 id（assistant 占位行）
     * @param status  目标状态（SUCCESS / FAILED）
     * @param content 目标内容（摘要 / 可读错误文案）
     * @return 受影响行数（0 表示已被其他路径收口或不存在）
     */
    @Update("UPDATE chat_message SET status = #{status}, content = #{content} "
            + "WHERE id = #{id} AND status = 'GENERATING'")
    int finishGenerating(@Param("id") Long id,
                         @Param("status") String status,
                         @Param("content") String content);

    /**
     * 结束生成占位并写入工具调用轨迹 JSON（方案 18 2.2）：
     * 仅当当前状态仍为 GENERATING 时条件更新；原生应用 / 无轨迹时 toolCalls 为空。
     *
     * @param id        消息 id（assistant 占位行）
     * @param status    目标状态（SUCCESS / FAILED）
     * @param content   目标内容（摘要 / 可读错误文案）
     * @param toolCalls 工具调用轨迹 JSON（可为 null）
     * @return 受影响行数
     */
    @Update("UPDATE chat_message SET status = #{status}, content = #{content}, toolCalls = #{toolCalls} "
            + "WHERE id = #{id} AND status = 'GENERATING'")
    int finishGeneratingWithTrace(@Param("id") Long id,
                                  @Param("status") String status,
                                  @Param("content") String content,
                                  @Param("toolCalls") String toolCalls);
}
