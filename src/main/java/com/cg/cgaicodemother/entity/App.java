package com.cg.cgaicodemother.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 应用实体（对应表 app）
 *
 * <p>字段名与数据库列名一致（驼峰），无需下划线映射。
 * <p>本模块手动管理删除标记（不走全局逻辑删除）：管理员需按任意字段查询（含 isDelete），
 * 且删除时需置空 deployKey 释放唯一键。由于全局配置 logic-delete-field=isDelete 会对所有含
 * isDelete 字段的实体自动追加 isDelete=0，故此处 Java 字段名刻意命名为 deleted，通过
 * {@code @TableField("isDelete")} 映射到数据库列 isDelete —— 从而豁免全局逻辑删除，
 * 且不影响 User / AiApp 等依赖全局逻辑删除的实体。
 */
@Data
@TableName("app")
public class App implements Serializable {

    /** 应用ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 应用名称 */
    private String appName;

    /** 应用封面 URL */
    private String cover;

    /** 应用初始化 prompt */
    private String initPrompt;

    /** 代码生成类型：single / multi / vue */
    private String codeGenType;

    /** 是否已生成过代码：0-否 / 1-是（首次生成后置 1）。generated 是 MySQL 8.0 保留字，须反引号转义 */
    @TableField("`generated`")
    private Integer generated;

    /** 部署标识（6 位英文数字，唯一） */
    private String deployKey;

    /** 部署时间 */
    private LocalDateTime deployedTime;

    /** 部署状态：NOT_DEPLOYED / DEPLOYING / DEPLOYED / FAILED（枚举 DeployStatusEnum） */
    private String deployStatus;

    /** 工程项目构建状态：NOT_BUILT / BUILDING / SUCCESS / FAILED（枚举 BuildStatusEnum） */
    private String buildStatus;

    /** 最近一次构建结束时间（成功或失败） */
    private LocalDateTime buildTime;

    /** 构建失败原因摘要（仅 FAILED 时有值） */
    private String buildError;

    /** 优先级（>0 视为精选，越大越靠前） */
    private Integer priority;

    /** 创建用户 id */
    private Long userId;

    /** 编辑时间 */
    private LocalDateTime editTime;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    /** 是否删除：0-否 / 1-是（Java 字段名用 deleted 以豁免全局逻辑删除，映射到列 isDelete） */
    @TableField("isDelete")
    private Integer deleted;
}
