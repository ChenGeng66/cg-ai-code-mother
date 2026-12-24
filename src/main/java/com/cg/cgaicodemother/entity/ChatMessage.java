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

    /** 消息内容（user 存原文；assistant 存生成摘要） */
    private String content;

    /** 创建时间 */
    private LocalDateTime createTime;
}
