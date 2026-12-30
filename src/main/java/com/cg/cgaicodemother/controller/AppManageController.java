package com.cg.cgaicodemother.controller;

import com.cg.cgaicodemother.common.PageResult;
import com.cg.cgaicodemother.common.Result;
import com.cg.cgaicodemother.dto.AppCreateDTO;
import com.cg.cgaicodemother.dto.AppUpdateDTO;
import com.cg.cgaicodemother.service.AppCodeDownloadService;
import com.cg.cgaicodemother.service.AppManageService;
import com.cg.cgaicodemother.vo.AppFileVO;
import com.cg.cgaicodemother.vo.AppInfoVO;
import com.cg.cgaicodemother.vo.MyAppStatsVO;
import com.cg.cgaicodemother.vo.PreviewVO;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 应用模块接口 - 用户端（路径不加 /api，context-path 已为 /api）。
 *
 * <p>与上一期 AI 生成模块 {@link AppController}（/app）区分，本接口前缀为 /app/manage。
 * 全部接口走 JWT 拦截器，需登录。
 */
@RestController
@RequestMapping("/app/manage")
public class AppManageController {

    private final AppManageService appManageService;

    public AppManageController(AppManageService appManageService) {
        this.appManageService = appManageService;
    }

    /** 创建应用（initPrompt 必填） */
    @PostMapping("/create")
    public Result<AppInfoVO> create(@Valid @RequestBody AppCreateDTO dto) {
        return Result.success(appManageService.create(dto));
    }

    /** 修改自己的应用（目前仅支持修改应用名称） */
    @PostMapping("/update/{appId}")
    public Result<Boolean> update(@PathVariable Long appId, @Valid @RequestBody AppUpdateDTO dto) {
        appManageService.updateOwn(appId, dto);
        return Result.success(true);
    }

    /** 上传应用封面（所有者或管理员；multipart 字段名 file，≤2MB，jpg/jpeg/png/webp/gif） */
    @PostMapping("/{appId}/cover")
    public Result<String> uploadCover(@PathVariable Long appId, @RequestParam("file") MultipartFile file) {
        return Result.success(appManageService.uploadCover(appId, file));
    }

    /** 移除应用封面，恢复统一的小站插画封面（所有者或管理员） */
    @PostMapping("/{appId}/cover/remove")
    public Result<Boolean> removeCover(@PathVariable Long appId) {
        appManageService.removeCover(appId);
        return Result.success(true);
    }

    /** 删除自己的应用 */
    @PostMapping("/delete/{appId}")
    public Result<Boolean> delete(@PathVariable Long appId) {
        appManageService.deleteOwn(appId);
        return Result.success(true);
    }

    /** 查看自己的应用详情 */
    @GetMapping("/detail/{appId}")
    public Result<AppInfoVO> detail(@PathVariable Long appId) {
        return Result.success(appManageService.detailOwn(appId));
    }

    /** 我的应用列表（支持按名称查询与上线状态过滤，每页最多 20 条） */
    @GetMapping("/list")
    public Result<PageResult<AppInfoVO>> list(
            @RequestParam(required = false) String appName,
            @RequestParam(required = false) Boolean deployed,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize) {
        return Result.success(appManageService.listMine(appName, deployed, pageNum, pageSize));
    }

    /** 我的作品统计（总数 / 已上线 / 未上线） */
    @GetMapping("/stats")
    public Result<MyAppStatsVO> stats() {
        return Result.success(appManageService.myStats());
    }

    /** 精选应用列表（支持按名称查询，每页最多 20 条） */
    @GetMapping("/featured")
    public Result<PageResult<AppInfoVO>> featured(
            @RequestParam(required = false) String appName,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize) {
        return Result.success(appManageService.listFeatured(appName, pageNum, pageSize));
    }

    /** 预览（内联 HTML，归属校验后读取）；visualEdit=true 时在返回前注入选择脚本（仅工作台使用） */
    @GetMapping("/{appId}/preview")
    public Result<PreviewVO> preview(@PathVariable Long appId,
                                     @RequestParam(defaultValue = "false") boolean visualEdit) {
        return Result.success(appManageService.preview(appId, visualEdit));
    }

    /** 源码（原始文件列表，归属校验后读取） */
    @GetMapping("/{appId}/source")
    public Result<List<AppFileVO>> source(@PathVariable Long appId) {
        return Result.success(appManageService.source(appId));
    }

    /**
     * 下载源码（ZIP）：仅创建者本人；打包原始工程目录并排除 node_modules / dist / build / 隐藏文件。
     * 成功时直接返回 ZIP 字节流（Content-Disposition: attachment），失败时由全局异常处理返回 JSON Result。
     */
    @GetMapping("/{appId}/download")
    public ResponseEntity<byte[]> download(@PathVariable Long appId) {
        AppCodeDownloadService.DownloadFile file = appManageService.download(appId);
        String encoded = URLEncoder.encode(file.filename(), StandardCharsets.UTF_8).replace("+", "%20");
        String asciiFallback = "app-" + appId + "-source.zip";
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .contentLength(file.content().length)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + asciiFallback + "\"; filename*=UTF-8''" + encoded)
                .cacheControl(CacheControl.noStore())
                .body(file.content());
    }
}
