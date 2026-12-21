-- ============================================================
-- 应用模块： chat_message 表（应用对话消息）
-- 字段一律用驼峰（项目 mybatis-plus map-underscore-to-camel-case: false）
-- 每轮 chatToGenCode 成功后追加 user + assistant 两条；不直接存 userId，
-- 通过 appId 关联 app 表归属，读取时先校验 app 归属。
-- ============================================================
USE cg_ai_code_mother;

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS chat_message
(
    id         BIGINT      NOT NULL AUTO_INCREMENT COMMENT 'id',
    appId      BIGINT      NOT NULL COMMENT '应用 id',
    role       VARCHAR(16) NOT NULL COMMENT '角色：user / assistant',
    content    TEXT                  COMMENT '消息内容（user 存原文；assistant 存生成摘要）',
    createTime DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_appId (appId)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = '应用对话消息';
