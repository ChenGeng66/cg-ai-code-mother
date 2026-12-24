package com.cg.cgaicodemother.controller;

import com.cg.cgaicodemother.common.Result;
import com.cg.cgaicodemother.service.AppDeployService;
import com.cg.cgaicodemother.vo.DeployVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 应用部署接口 - 用户端（方案 10 第 6.1 节，路径不加 /api，context-path 已为 /api）。
 *
 * <p>前缀 /app/deploy，与 /app/manage、/app/chat、旧 /app 区分。全部需登录 + 应用归属校验；
 * 部署后对外链接由独立 nginx 容器（8090）托管，公开免登录访问，与主站不同源。
 */
@RestController
@RequestMapping("/app/deploy")
public class AppDeployController {

    private final AppDeployService appDeployService;

    public AppDeployController(AppDeployService appDeployService) {
        this.appDeployService = appDeployService;
    }

    /** 部署 / 重新部署（异步，返回 DEPLOYING；前端轮询 status 直到 DEPLOYED/FAILED） */
    @PostMapping("/{appId}/deploy")
    public Result<DeployVO> deploy(@PathVariable Long appId) {
        return Result.success(appDeployService.deploy(appId));
    }

    /** 取消部署（下线）：删部署目录、链接失效、状态回未部署 */
    @PostMapping("/{appId}/offline")
    public Result<DeployVO> offline(@PathVariable Long appId) {
        return Result.success(appDeployService.offline(appId));
    }

    /** 查询部署状态 + 访问链接（供前端轮询） */
    @GetMapping("/{appId}/status")
    public Result<DeployVO> status(@PathVariable Long appId) {
        return Result.success(appDeployService.status(appId));
    }
}
