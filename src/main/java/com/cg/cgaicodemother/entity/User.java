package com.cg.cgaicodemother.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户实体（对应表 user）
 *
 * <p>字段名与数据库列名一致（驼峰），无需下划线映射。
 * userPassword 仅用于服务端校验，绝不直接返回给前端（统一使用 VO）。
 */
@Data
@TableName("user")
public class User implements Serializable {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 账号（登录用，唯一，大小写不敏感） */
    private String userAccount;

    /** 密码（BCrypt 哈希） */
    private String userPassword;

    /** 用户昵称 */
    private String userName;

    /** 用户头像 URL */
    private String userAvatar;

    /** 用户简介 */
    private String userProfile;

    /** 角色：user-普通用户 / admin-管理员 */
    private String userRole;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    /** 是否删除：0-否 / 1-是 */
    @TableLogic
    private Integer isDelete;
}
