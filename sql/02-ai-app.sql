-- ============================================================
-- AI 应用生成模块： ai_app 表
-- 字段一律用驼峰（项目 mybatis-plus map-underscore-to-camel-case: false）
-- 代码正文不入库，落盘到 {app.upload.dir}/app-code/{userId}/{appId}/
-- ============================================================
USE cg_ai_code_mother;

SET NAMES utf8mb4;

DROP TABLE IF EXISTS ai_app;

CREATE TABLE ai_app (
  id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '应用ID',
  userId        BIGINT       NOT NULL                COMMENT '所有者用户ID',
  appName       VARCHAR(128) NOT NULL DEFAULT '未命名应用' COMMENT '应用名称',
  generateMode  VARCHAR(16)  NOT NULL                COMMENT '生成模式：single / multi',
  codeDir       VARCHAR(512) NOT NULL                COMMENT '代码目录相对路径',
  fileManifest  JSON                                 COMMENT '文件清单：[{"path":"index.html"}]',
  createTime    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updateTime    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  isDelete      TINYINT(1)   NOT NULL DEFAULT 0      COMMENT '逻辑删除：0-否 1-是',
  PRIMARY KEY (id),
  KEY idx_userId (userId)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI生成应用';
