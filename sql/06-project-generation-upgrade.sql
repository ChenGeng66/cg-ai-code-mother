-- ============================================================
-- 工程项目生成模块：app / chat_message 升级脚本（既有库手动执行一次）
-- 新库直接执行 sql/03-app.sql、sql/04-chat-message.sql 即可，无需执行本脚本。
-- 说明：
--   1) app 表新增构建状态字段 buildStatus / buildTime / buildError（默认 NOT_BUILT）；
--   2) chat_message 表新增 toolCalls（工具调用轨迹 JSON）；
--   3) 脚本非幂等（MySQL 8 不支持 ADD COLUMN IF NOT EXISTS），重复执行报错属预期。
-- ============================================================
USE cg_ai_code_mother;
SET NAMES utf8mb4;

ALTER TABLE app
    ADD COLUMN buildStatus VARCHAR(16) NOT NULL DEFAULT 'NOT_BUILT'
        COMMENT '工程项目构建状态：NOT_BUILT/BUILDING/SUCCESS/FAILED' AFTER deployStatus,
    ADD COLUMN buildTime DATETIME DEFAULT NULL
        COMMENT '最近一次构建结束时间（成功或失败）' AFTER buildStatus,
    ADD COLUMN buildError VARCHAR(512) DEFAULT NULL
        COMMENT '构建失败原因摘要（仅 FAILED 时有值）' AFTER buildTime;

ALTER TABLE chat_message
    ADD COLUMN toolCalls MEDIUMTEXT DEFAULT NULL
        COMMENT 'assistant 消息的工具调用轨迹 JSON（仅工程项目生成使用；user 消息为空）' AFTER content;
