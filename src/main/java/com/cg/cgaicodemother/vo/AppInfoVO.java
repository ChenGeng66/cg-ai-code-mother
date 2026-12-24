package com.cg.cgaicodemother.vo;

import com.cg.cgaicodemother.entity.App;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 应用信息视图对象（列表 / 详情通用，不含代码正文）
 */
@Data
public class AppInfoVO implements Serializable {

    private Long id;
    private String appName;
    private String cover;
    private String initPrompt;
    private String codeGenType;
    /** 是否已生成过代码：0-否 / 1-是 */
    private Integer generated;
    private String deployKey;
    private LocalDateTime deployedTime;
    /** 部署状态：NOT_DEPLOYED / DEPLOYING / DEPLOYED / FAILED */
    private String deployStatus;
    /** 部署访问链接（仅 DEPLOYED 时由 deploy.public-base-url + deployKey 运行时拼出，不入库） */
    private String deployUrl;
    private Integer priority;
    private Long userId;
    /** 创建者昵称（列表/详情回填，便于前端展示作者信息） */
    private String userName;
    /** 创建者头像 URL（列表/详情回填，可为空） */
    private String userAvatar;
    private LocalDateTime editTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    /** 是否删除：0-否 / 1-是（管理端查询可据此区分已删除记录） */
    private Integer isDelete;

    public static AppInfoVO from(App app) {
        if (app == null) {
            return null;
        }
        AppInfoVO vo = new AppInfoVO();
        vo.setId(app.getId());
        vo.setAppName(app.getAppName());
        vo.setCover(app.getCover());
        vo.setInitPrompt(app.getInitPrompt());
        vo.setCodeGenType(app.getCodeGenType());
        vo.setGenerated(app.getGenerated());
        vo.setDeployKey(app.getDeployKey());
        vo.setDeployedTime(app.getDeployedTime());
        vo.setDeployStatus(app.getDeployStatus());
        vo.setPriority(app.getPriority());
        vo.setUserId(app.getUserId());
        vo.setEditTime(app.getEditTime());
        vo.setCreateTime(app.getCreateTime());
        vo.setUpdateTime(app.getUpdateTime());
        vo.setIsDelete(app.getDeleted());
        return vo;
    }
}
