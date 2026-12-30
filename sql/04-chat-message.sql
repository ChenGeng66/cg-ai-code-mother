-- ============================================================
-- 应用模块： chat_message 表（应用对话消息）
-- 字段一律用驼峰（项目 mybatis-plus map-underscore-to-camel-case: false）
-- 两阶段占位落库：受理后同事务写入 user + assistant(GENERATING) 两行，
-- 生成结束条件更新 assistant 为 SUCCESS（摘要）或 FAILED（可读错误文案）。
-- 不直接存 userId，通过 appId 关联 app 表归属，读取时先校验 app 归属。
-- 既有库升级见 sql/05-chat-message-upgrade.sql（勿在新库重复执行）。
-- ============================================================
USE cg_ai_code_mother;

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS chat_message
(
    id         BIGINT      NOT NULL AUTO_INCREMENT COMMENT 'id',
    appId      BIGINT      NOT NULL COMMENT '应用 id',
    role       VARCHAR(16) NOT NULL COMMENT '角色：user / assistant',
    content    TEXT                  COMMENT '消息内容：user 存需求原文；assistant 成功存生成摘要、失败存可读错误文案',
    toolCalls  MEDIUMTEXT            COMMENT 'assistant 消息的工具调用轨迹 JSON（仅工程项目生成使用；user 消息为空）',
    visualSelection MEDIUMTEXT       COMMENT 'user 消息的选中元素摘要 JSON（可视化修改；assistant 消息为空）',
    status     VARCHAR(16) NOT NULL DEFAULT 'SUCCESS' COMMENT '消息状态：user 固定 SUCCESS；assistant：GENERATING / SUCCESS / FAILED',
    createTime DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（占位/用户消息为受理时刻）',
    PRIMARY KEY (id),
    KEY idx_appId_id (appId, id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = '应用对话消息';
