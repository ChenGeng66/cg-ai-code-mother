package com.cg.cgaicodemother.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 生成应用实体（对应表 ai_app）
 *
 * <p>字段名与数据库列名一致（驼峰），无需下划线映射。
 * codeDir 存代码目录相对路径，fileManifest 存文件清单 JSON，代码正文落盘不入库。
 */
@Data
@TableName("ai_app")
public class AiApp implements Serializable {

    /** 应用ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所有者用户ID */
    private Long userId;

    /** 应用名称 */
    private String appName;

    /** 生成模式：single / multi */
    private String generateMode;

    /** 代码目录相对路径（相对 app-code 根目录） */
    private String codeDir;

    /** 文件清单 JSON：[{"path":"index.html"}] */
    private String fileManifest;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    /** 是否删除：0-否 / 1-是 */
    @TableLogic
    private Integer isDelete;
}
