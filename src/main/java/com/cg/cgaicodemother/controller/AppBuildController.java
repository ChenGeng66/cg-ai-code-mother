package com.cg.cgaicodemother.controller;

import com.cg.cgaicodemother.common.Result;
import com.cg.cgaicodemother.service.project.AppBuildService;
import com.cg.cgaicodemother.vo.BuildLogVO;
import com.cg.cgaicodemother.vo.BuildVO;
import com.cg.cgaicodemother.vo.ProjectPreviewVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工程项目构建接口（方案 18 7.2）：前缀 /app/build，全部要求登录 + 应用归属校验 + 仅工程项目。
 *
 * <p>路径不加 /api（context-path 已为 /api）。预览地址由独立 8125 预览服务提供，本接口只负责签发带签名的 URL。
 */
@RestController
@RequestMapping("/app/build")
public class AppBuildController {

    private final AppBuildService appBuildService;

    public AppBuildController(AppBuildService appBuildService) {
        this.appBuildService = appBuildService;
    }

    /** 查询构建状态（所有者） */
    @GetMapping("/{appId}/status")
    public Result<BuildVO> status(@PathVariable Long appId) {
        return Result.success(appBuildService.status(appId));
    }

    /** 手动重新构建（所有者）；构建中 40903，无源码 40012 */
    @PostMapping("/{appId}/build")
    public Result<BuildVO> build(@PathVariable Long appId) {
        return Result.success(appBuildService.build(appId));
    }

    /** 读取构建日志增量（所有者；offset 为字符偏移，单次上限 64KB） */
    @GetMapping("/{appId}/log")
    public Result<BuildLogVO> log(@PathVariable Long appId,
                                  @RequestParam(defaultValue = "0") long offset) {
        return Result.success(appBuildService.log(appId, offset));
    }

    /** 获取构建产物预览签名地址（所有者；需构建成功） */
    @GetMapping("/{appId}/preview")
    public Result<ProjectPreviewVO> preview(@PathVariable Long appId) {
        return Result.success(appBuildService.preview(appId));
    }
}
