-- ============================================================
-- 对话历史模块：chat_message 升级脚本（既有库手动执行一次）
-- 新库直接执行 sql/04-chat-message.sql 即可，无需执行本脚本。
-- 说明：
--   1) 新增 status 列，旧数据默认回填 SUCCESS；
--   2) 删除冗余索引 idx_appId，新增复合索引 idx_appId_id(appId, id)；
--   3) 脚本非幂等（MySQL 8 不支持 ADD COLUMN IF NOT EXISTS），重复执行报错属预期。
-- ============================================================
USE cg_ai_code_mother;
SET NAMES utf8mb4;

ALTER TABLE chat_message
    ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'SUCCESS'
        COMMENT '消息状态：user 固定 SUCCESS；assistant：GENERATING / SUCCESS / FAILED' AFTER content,
    DROP INDEX idx_appId,
    ADD INDEX idx_appId_id (appId, id);
