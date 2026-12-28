-- ============================================================
-- 应用模块： app 表（平台化应用）
-- 字段一律用驼峰（项目 mybatis-plus map-underscore-to-camel-case: false）
-- deployKey 为 6 位英文数字唯一标识，作为部署沙箱的隔离与访问路径；逻辑删除时置空以释放唯一键
-- ============================================================
USE cg_ai_code_mother;

SET NAMES utf8mb4;

DROP TABLE IF EXISTS app;

CREATE TABLE app
(
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT 'id',
    appName      VARCHAR(256)          DEFAULT NULL COMMENT '应用名称',
    cover        VARCHAR(512)          DEFAULT NULL COMMENT '应用封面 URL',
    initPrompt   TEXT                  DEFAULT NULL COMMENT '应用初始化 prompt',
    codeGenType  VARCHAR(64)           DEFAULT NULL COMMENT '代码生成类型（枚举：single / multi / vue）',
    `generated`  TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否已生成过代码：0-否 1-是',
    deployKey    VARCHAR(64)           DEFAULT NULL COMMENT '部署标识（6 位英文数字，唯一）',
    deployedTime DATETIME              DEFAULT NULL COMMENT '部署时间',
    deployStatus VARCHAR(16)  NOT NULL DEFAULT 'NOT_DEPLOYED' COMMENT '部署状态：NOT_DEPLOYED/DEPLOYING/DEPLOYED/FAILED',
    buildStatus  VARCHAR(16)  NOT NULL DEFAULT 'NOT_BUILT' COMMENT '工程项目构建状态：NOT_BUILT/BUILDING/SUCCESS/FAILED',
    buildTime    DATETIME              DEFAULT NULL COMMENT '最近一次构建结束时间（成功或失败）',
    buildError   VARCHAR(512)          DEFAULT NULL COMMENT '构建失败原因摘要（仅 FAILED 时有值）',
    priority     INT          NOT NULL DEFAULT 0 COMMENT '优先级（>0 视为精选，越大越靠前）',
    userId       BIGINT       NOT NULL COMMENT '创建用户 id',
    editTime     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '编辑时间',
    createTime   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updateTime   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    isDelete     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否删除：0-否 1-是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_deployKey (deployKey),
    KEY idx_appName (appName),
    KEY idx_userId (userId)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = '应用';
