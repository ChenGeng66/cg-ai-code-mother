-- ============================================================
-- 用户模块建表脚本
-- 项目：cg-ai-code-mother
-- 说明：供本地启动 / 新开发者初始化数据库使用
-- 建议库名：cg_ai_code_mother（application.yml 尚未配置 datasource，
--          配置时请在 url 中指定该库名，例如：
--          jdbc:mysql://localhost:3306/cg_ai_code_mother?... ）
-- ============================================================

-- 确保脚本中的中文（如管理员昵称）以 utf8mb4 写入
SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS `cg_ai_code_mother`
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_unicode_ci;

USE `cg_ai_code_mother`;

-- ----------------------------
-- 用户表
-- 角色用字段枚举（user / admin），不单独建角色表
-- 密码使用 BCrypt 加密存储
-- 删除采用逻辑删除（isDelete = 1），查询时默认过滤
-- ----------------------------
DROP TABLE IF EXISTS `user`;

CREATE TABLE `user` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `userAccount`   VARCHAR(256) NOT NULL                COMMENT '账号（登录用，唯一）',
  `userPassword`  VARCHAR(512) NOT NULL                COMMENT '密码（BCrypt 加密存储）',
  `userName`      VARCHAR(256) DEFAULT NULL            COMMENT '用户昵称',
  `userAvatar`    VARCHAR(1024) DEFAULT NULL           COMMENT '用户头像 URL',
  `userProfile`   VARCHAR(512) DEFAULT NULL            COMMENT '用户简介',
  `userRole`      VARCHAR(32)  NOT NULL DEFAULT 'user' COMMENT '角色：user-普通用户 / admin-管理员',
  `createTime`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updateTime`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `isDelete`      TINYINT      NOT NULL DEFAULT 0      COMMENT '是否删除：0-否 / 1-是（逻辑删除）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_userAccount` (`userAccount`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

-- ----------------------------
-- 种子数据：初始管理员
-- 账号：admin  密码：admin123（BCrypt 哈希，Hutool BCrypt 生成并已校验）
-- 说明：
--   1) 管理员账号不可被删除（删除接口对 admin 角色返回 40300）
--   2) 本期无「创建管理员」入口，系统管理员即此一条（或手工 SQL 增加）
--   3) 本期无改密码功能，如需改密请手工更新 userPassword 为新的 BCrypt 哈希
-- ----------------------------
INSERT INTO `user` (`userAccount`, `userPassword`, `userName`, `userRole`, `isDelete`)
VALUES ('admin', '$2a$10$Uaqg0LWlBs5kAWgAgkE4O.ZTuOA2oaQIgM89vTw8dU.L1NwLsQ8m6', '管理员', 'admin', 0);
