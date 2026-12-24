package com.cg.cgaicodemother.controller;

import com.cg.cgaicodemother.annotation.AuthCheck;
import com.cg.cgaicodemother.common.PageResult;
import com.cg.cgaicodemother.common.Result;
import com.cg.cgaicodemother.dto.AppAdminUpdateDTO;
import com.cg.cgaicodemother.dto.AppQueryDTO;
import com.cg.cgaicodemother.service.AppDeployService;
import com.cg.cgaicodemother.service.AppManageService;
import com.cg.cgaicodemother.vo.AppInfoVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 应用管理接口（仅管理员可用），与 {@link AdminUserController} 风格一致。
 */
@RestController
@RequestMapping("/admin/app")
public class AdminAppController {

    private final AppManageService appManageService;
    private final AppDeployService appDeployService;

    public AdminAppController(AppManageService appManageService, AppDeployService appDeployService) {
        this.appManageService = appManageService;
        this.appDeployService = appDeployService;
    }

    /** 分页查询应用列表（支持根据除时间外的任何字段查询，每页数量不限） */
    @GetMapping("/list")
    @AuthCheck(mustRole = "admin")
    public Result<PageResult<AppInfoVO>> list(
            @RequestParam(required = false) Long id,
            @RequestParam(required = false) String appName,
            @RequestParam(required = false) String cover,
            @RequestParam(required = false) String initPrompt,
            @RequestParam(required = false) String codeGenType,
            @RequestParam(required = false) String deployKey,
            @RequestParam(required = false) String deployStatus,
            @RequestParam(required = false) Integer priority,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) Integer isDelete,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize) {
        AppQueryDTO query = new AppQueryDTO();
        query.setId(id);
        query.setAppName(appName);
        query.setCover(cover);
        query.setInitPrompt(initPrompt);
        query.setCodeGenType(codeGenType);
        query.setDeployKey(deployKey);
        query.setDeployStatus(deployStatus);
        query.setPriority(priority);
        query.setUserId(userId);
        query.setIsDelete(isDelete);
        return Result.success(appManageService.adminList(query, pageNum, pageSize));
    }

    /** 查看应用详情 */
    @GetMapping("/detail/{appId}")
    @AuthCheck(mustRole = "admin")
    public Result<AppInfoVO> detail(@PathVariable Long appId) {
        return Result.success(appManageService.adminDetail(appId));
    }

    /** 更新任意应用（应用名称 / 封面 / 优先级） */
    @PostMapping("/update/{appId}")
    @AuthCheck(mustRole = "admin")
    public Result<Boolean> update(@PathVariable Long appId, @Valid @RequestBody AppAdminUpdateDTO dto) {
        appManageService.adminUpdate(appId, dto);
        return Result.success(true);
    }

    /** 删除任意应用 */
    @PostMapping("/delete/{appId}")
    @AuthCheck(mustRole = "admin")
    public Result<Boolean> delete(@PathVariable Long appId) {
        appManageService.adminDelete(appId);
        return Result.success(true);
    }

    /** 强制下线任意应用（管理员只强制下线，不代为部署） */
    @PostMapping("/{appId}/offline")
    @AuthCheck(mustRole = "admin")
    public Result<Boolean> offline(@PathVariable Long appId) {
        appDeployService.adminOffline(appId);
        return Result.success(true);
    }
}
