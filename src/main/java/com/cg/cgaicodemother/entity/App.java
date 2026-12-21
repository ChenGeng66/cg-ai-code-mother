package com.cg.cgaicodemother.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 应用实体（对应表 app）
 *
 * <p>字段名与数据库列名一致（驼峰），无需下划线映射。
 * 本模块手动管理 isDelete（不使用 @TableLogic）：管理员需按任意字段查询（含 isDelete），
 * 且删除时需置空 deployKey 释放唯一键。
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

    /** 代码生成类型：single / multi */
    private String codeGenType;

    /** 部署标识（6 位英文数字，唯一） */
    private String deployKey;

    /** 部署时间 */
    private LocalDateTime deployedTime;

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

    /** 是否删除：0-否 / 1-是 */
    private Integer isDelete;
}
