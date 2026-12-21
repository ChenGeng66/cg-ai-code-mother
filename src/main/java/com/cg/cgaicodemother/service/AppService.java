package com.cg.cgaicodemother.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cg.cgaicodemother.common.PageResult;
import com.cg.cgaicodemother.entity.AiApp;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.exception.ThrowUtils;
import com.cg.cgaicodemother.mapper.AiAppMapper;
import com.cg.cgaicodemother.service.ai.CodeStorage;
import com.cg.cgaicodemother.vo.AppDetailVO;
import com.cg.cgaicodemother.vo.AppFileVO;
import com.cg.cgaicodemother.vo.AppVO;
import com.cg.cgaicodemother.vo.PreviewVO;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * AI 应用 CRUD 服务（方案 05 第九、十章）。
 *
 * <p>应用生成/修改的编排已迁至 {@link AppGenerationFacade}；本服务只负责
 * 列表、详情、预览、源码、重命名、删除。
 *
 * <p>归属校验前置：所有应用接口校验 userId == 当前用户，非所有者返回 40300。
 */
@Service
public class AppService {

    private final AiAppMapper aiAppMapper;
    private final CodeStorage codeStorage;

    public AppService(AiAppMapper aiAppMapper,
                      CodeStorage codeStorage) {
        this.aiAppMapper = aiAppMapper;
        this.codeStorage = codeStorage;
    }

    // ==================== CRUD ====================

    /** 我的应用列表（分页） */
    public PageResult<AppVO> list(Long userId, int pageNum, int pageSize) {
        LambdaQueryWrapper<AiApp> qw = new LambdaQueryWrapper<AiApp>()
                .eq(AiApp::getUserId, userId)
                .orderByDesc(AiApp::getId);
        Page<AiApp> page = aiAppMapper.selectPage(new Page<>(pageNum, pageSize), qw);
        List<AppVO> records = page.getRecords().stream().map(this::toVO).toList();
        return new PageResult<>(page.getTotal(), records);
    }

    /** 应用详情（含源码） */
    public AppDetailVO detail(Long userId, Long appId) {
        AiApp app = getOwnedApp(userId, appId);
        AppDetailVO vo = new AppDetailVO();
        vo.setId(app.getId());
        vo.setAppName(app.getAppName());
        vo.setGenerateMode(app.getGenerateMode());
        if (app.getCreateTime() != null) {
            vo.setCreateTime(app.getCreateTime());
        }
        if (app.getUpdateTime() != null) {
            vo.setUpdateTime(app.getUpdateTime());
        }
        List<AppFileVO> files = codeStorage.readFiles(userId, appId).stream()
                .map(f -> new AppFileVO(f.path(), f.content()))
                .toList();
        vo.setFiles(files);
        return vo;
    }

    /** 预览（内联 HTML） */
    public PreviewVO preview(Long userId, Long appId) {
        getOwnedApp(userId, appId);
        return new PreviewVO(codeStorage.buildInlineHtml(userId, appId));
    }

    /** 源码（原始文件） */
    public List<AppFileVO> source(Long userId, Long appId) {
        getOwnedApp(userId, appId);
        return codeStorage.readFiles(userId, appId).stream()
                .map(f -> new AppFileVO(f.path(), f.content()))
                .toList();
    }

    /** 重命名 */
    public void rename(Long userId, Long appId, String appName) {
        AiApp app = getOwnedApp(userId, appId);
        app.setAppName(appName);
        aiAppMapper.updateById(app);
    }

    /** 删除（逻辑删除 + 物理删代码目录） */
    public void delete(Long userId, Long appId) {
        getOwnedApp(userId, appId);
        aiAppMapper.deleteById(appId);
        codeStorage.delete(userId, appId);
    }

    // ==================== 内部方法 ====================

    /** 归属校验：查不到或非本人 → 40300/40400（供生成门面复用） */
    public AiApp getOwnedApp(Long userId, Long appId) {
        AiApp app = aiAppMapper.selectById(appId);
        ThrowUtils.throwIf(app == null, ErrorCode.NOT_FOUND_ERROR, "应用不存在");
        ThrowUtils.throwIf(!userId.equals(app.getUserId()), ErrorCode.NO_AUTH_ERROR, "无权访问该应用");
        return app;
    }

    private AppVO toVO(AiApp app) {
        AppVO vo = new AppVO();
        vo.setId(app.getId());
        vo.setAppName(app.getAppName());
        vo.setGenerateMode(app.getGenerateMode());
        vo.setCreateTime(app.getCreateTime());
        vo.setUpdateTime(app.getUpdateTime());
        return vo;
    }
}
