-- ============================================================
-- 可视化修改模块：chat_message 升级脚本（既有库手动执行一次）
-- 新库直接执行 sql/04-chat-message.sql 即可，无需执行本脚本。
-- 说明：
--   1) chat_message 表新增 visualSelection（user 消息的选中元素摘要 JSON，assistant 为空）；
--   2) 仅新增可空列，不改索引、不改既有数据，历史消息该列为 NULL；
--   3) 脚本非幂等（MySQL 8 不支持 ADD COLUMN IF NOT EXISTS），重复执行报错属预期。
-- ============================================================
USE cg_ai_code_mother;
SET NAMES utf8mb4;

ALTER TABLE chat_message
    ADD COLUMN visualSelection MEDIUMTEXT DEFAULT NULL
        COMMENT 'user 消息的选中元素摘要 JSON（可视化修改；assistant 消息为空）' AFTER toolCalls;
