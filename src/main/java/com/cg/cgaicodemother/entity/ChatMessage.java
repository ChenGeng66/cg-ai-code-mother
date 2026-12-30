package com.cg.cgaicodemother.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 应用对话消息实体（对应表 chat_message）
 *
 * <p>字段名与数据库列名一致（驼峰），无需下划线映射。
 * <p>不直接存 userId，通过 appId 关联 app 表归属；读取时先校验 app 归属。
 */
@Data
@TableName("chat_message")
public class ChatMessage implements Serializable {

    /** 消息 id */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 应用 id */
    private Long appId;

    /** 角色：user / assistant */
    private String role;

    /** 消息内容（user 存原文；assistant 成功存摘要、失败存可读错误文案） */
    private String content;

    /** user 消息的选中元素摘要 JSON（可视化修改；assistant 消息为空） */
    private String visualSelection;

    /** 工具调用轨迹 JSON（仅工程项目生成使用；user 消息为空，原生应用为空） */
    private String toolCalls;

    /** 消息状态：user 固定 SUCCESS；assistant：GENERATING / SUCCESS / FAILED（枚举 ChatMessageStatusEnum） */
    private String status;

    /** 创建时间（占位 / 用户消息为受理时刻） */
    private LocalDateTime createTime;
}
