package com.cg.cgaicodemother.service;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cg.cgaicodemother.common.PageResult;
import com.cg.cgaicodemother.context.UserContext;
import com.cg.cgaicodemother.dto.AppAdminUpdateDTO;
import com.cg.cgaicodemother.dto.AppCreateDTO;
import com.cg.cgaicodemother.dto.AppQueryDTO;
import com.cg.cgaicodemother.dto.AppUpdateDTO;
import com.cg.cgaicodemother.entity.App;
import com.cg.cgaicodemother.entity.User;
import com.cg.cgaicodemother.enums.AppGenerationTypeEnum;
import com.cg.cgaicodemother.enums.DeployStatusEnum;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.exception.ThrowUtils;
import com.cg.cgaicodemother.mapper.AppMapper;
import com.cg.cgaicodemother.mapper.UserMapper;
import com.cg.cgaicodemother.service.ai.AppCodeStorage;
import com.cg.cgaicodemother.service.ai.AppDeployStorage;
import com.cg.cgaicodemother.service.project.AppBuildStorage;
import com.cg.cgaicodemother.service.project.ProjectCodeStorage;
import com.cg.cgaicodemother.service.visual.VisualEditHtmlInjector;
import com.cg.cgaicodemother.vo.AppFileVO;
import com.cg.cgaicodemother.vo.AppInfoVO;
import com.cg.cgaicodemother.vo.MyAppStatsVO;
import com.cg.cgaicodemother.vo.PreviewVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 应用模块业务逻辑（用户端 + 管理端）。
 *
 * <p>与上一期 AI 生成模块（{@link AppService}）独立：本服务负责 app 表的应用创建、
 * 信息修改、删除、详情、分页列表、精选列表以及管理员的查询与管理。
 *
 * <p>手动管理 isDelete：用户端一律过滤 isDelete=0；管理员端可按任意字段查询（含 isDelete）。
 */
@Slf4j
@Service
public class AppManageService {

    /** 用户端分页每页上限 */
    private static final int USER_PAGE_SIZE_MAX = 20;
    /** 默认应用名称 */
    private static final String DEFAULT_APP_NAME = "未命名应用";
    /** deployKey 字符集：大小写字母 + 数字 */
    private static final String DEPLOY_KEY_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    /** deployKey 长度 */
    private static final int DEPLOY_KEY_LENGTH = 6;

    /** 封面图片大小上限 2MB（与头像一致） */
    private static final long MAX_COVER_SIZE = 2L * 1024 * 1024;
    /** 封面允许的图片扩展名 */
    private static final Set<String> ALLOWED_COVER_EXT = Set.of("jpg", "jpeg", "png", "webp", "gif");
    /** 封面本地访问 URL 前缀 */
    private static final String COVER_URL_PREFIX = "/api/files/cover/";
    /** 管理员角色 */
    private static final String ROLE_ADMIN = "admin";

    private final AppMapper appMapper;
    private final UserMapper userMapper;
    private final AppCodeStorage appCodeStorage;
    private final ChatMessageService chatMessageService;
    private final AppDeployStorage appDeployStorage;
    private final ProjectCodeStorage projectCodeStorage;
    private final AppBuildStorage appBuildStorage;
    private final AppCodeDownloadService appCodeDownloadService;
    private final AppGenerationTypeRouter typeRouter;
    private final VisualEditHtmlInjector visualEditHtmlInjector;
    private final String deployPublicBaseUrl;
    private final String uploadDir;

    public AppManageService(AppMapper appMapper,
                            UserMapper userMapper,
                            AppCodeStorage appCodeStorage,
                            ChatMessageService chatMessageService,
                            AppDeployStorage appDeployStorage,
                            ProjectCodeStorage projectCodeStorage,
                            AppBuildStorage appBuildStorage,
                            AppCodeDownloadService appCodeDownloadService,
                            AppGenerationTypeRouter typeRouter,
                            VisualEditHtmlInjector visualEditHtmlInjector,
                            @Value("${deploy.public-base-url:http://localhost:8090}") String deployPublicBaseUrl,
                            @Value("${app.upload.dir:./uploads}") String uploadDir) {
        this.appMapper = appMapper;
        this.userMapper = userMapper;
        this.appCodeStorage = appCodeStorage;
        this.chatMessageService = chatMessageService;
        this.appDeployStorage = appDeployStorage;
        this.projectCodeStorage = projectCodeStorage;
        this.appBuildStorage = appBuildStorage;
        this.appCodeDownloadService = appCodeDownloadService;
        this.typeRouter = typeRouter;
        this.visualEditHtmlInjector = visualEditHtmlInjector;
        this.deployPublicBaseUrl = deployPublicBaseUrl;
        this.uploadDir = uploadDir;
    }

    // ==================== 用户端 ====================

    /**
     * 创建应用：initPrompt 必填；appName 可选（缺省「未命名应用」）；生成唯一 deployKey。
     * <p>生成形态（codeGenType）对用户透明：不传时由 {@link AppGenerationTypeRouter}
     * 调用模型按 initPrompt 智能判定（vue / multi / single），模型不可用时自动回退
     * {@link AppGenerationTypeInferrer} 规则判定；显式传入时保留覆盖能力（调试 / 兼容旧调用）。
     */
    public AppInfoVO create(AppCreateDTO dto) {
        Long userId = requireLoginUserId();
        String prompt = dto.getInitPrompt();
        ThrowUtils.throwIf(StrUtil.isBlank(prompt), ErrorCode.PARAMS_ERROR, "初始化 prompt 不能为空");

        String codeGenType = resolveCodeGenType(dto.getCodeGenType(), prompt);
        String appName = StrUtil.isBlank(dto.getAppName()) ? DEFAULT_APP_NAME : dto.getAppName();

        App app = new App();
        app.setUserId(userId);
        app.setAppName(appName);
        app.setInitPrompt(prompt);
        app.setCodeGenType(codeGenType);
        app.setGenerated(0);
        app.setDeployStatus(DeployStatusEnum.NOT_DEPLOYED.getCode());
        app.setDeployKey(generateDeployKey());
        app.setPriority(0);
        app.setDeleted(0);
        appMapper.insert(app);
        return toInfoVO(appMapper.selectById(app.getId()));
    }

    /**
     * 用户修改自己的应用（目前仅支持修改应用名称）
     */
    public void updateOwn(Long appId, AppUpdateDTO dto) {
        Long userId = requireLoginUserId();
        App app = getOwnedApp(userId, appId);
        app.setAppName(dto.getAppName());
        app.setEditTime(LocalDateTime.now());
        appMapper.updateById(app);
    }

    /**
     * 上传应用封面（所有者本人或管理员）：≤2MB、扩展名白名单 + 图片魔数校验，UUID 重命名存储并回写 cover
     *
     * @return 可匿名访问的封面 URL（/api/files/cover/{uuid}.{ext}）
     */
    public String uploadCover(Long appId, MultipartFile file) {
        App app = getAccessibleApp(appId);
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请选择要上传的封面图片");
        }
        if (file.getSize() > MAX_COVER_SIZE) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "封面图片不能超过 2MB");
        }
        String ext = extractExtension(file.getOriginalFilename());
        if (ext == null || !ALLOWED_COVER_EXT.contains(ext)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "仅支持 jpg/jpeg/png/webp/gif 格式的图片");
        }
        try {
            byte[] bytes = file.getBytes();
            if (!isAllowedImageMagic(bytes)) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件内容不是有效的图片");
            }
            Path coverDir = resolveCoverDir();
            Files.createDirectories(coverDir);
            String filename = UUID.randomUUID().toString().replace("-", "") + "." + ext;
            Files.write(coverDir.resolve(filename), bytes);

            String coverUrl = COVER_URL_PREFIX + filename;
            String oldCover = app.getCover();
            appMapper.update(null, new LambdaUpdateWrapper<App>()
                    .eq(App::getId, appId)
                    .set(App::getCover, coverUrl)
                    .set(App::getEditTime, LocalDateTime.now()));
            deleteLocalCover(oldCover);
            return coverUrl;
        } catch (BusinessException e) {
            throw e;
        } catch (IOException e) {
            log.error("保存封面文件失败, appId={}", appId, e);
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "封面保存失败，请稍后重试");
        }
    }

    /**
     * 移除应用封面，恢复为统一的小站插画占位封面（所有者本人或管理员）
     */
    public void removeCover(Long appId) {
        App app = getAccessibleApp(appId);
        appMapper.update(null, new LambdaUpdateWrapper<App>()
                .eq(App::getId, appId)
                .set(App::getCover, null)
                .set(App::getEditTime, LocalDateTime.now()));
        deleteLocalCover(app.getCover());
    }

    /**
     * 用户删除自己的应用（逻辑删除 + 置空 deployKey 释放唯一键 + 清理代码目录与对话记录）
     */
    public void deleteOwn(Long appId) {
        Long userId = requireLoginUserId();
        App app = getOwnedApp(userId, appId);
        int rows = appMapper.logicDeleteById(appId);
        ThrowUtils.throwIf(rows == 0, ErrorCode.NOT_FOUND_ERROR, "应用不存在");
        cleanupAfterDelete(app);
    }

    /**
     * 用户查看自己的应用详情
     */
    public AppInfoVO detailOwn(Long appId) {
        Long userId = requireLoginUserId();
        return toInfoVO(getOwnedApp(userId, appId));
    }

    /** 预览：内联 HTML（归属校验后读取，受控接口）；工程项目走构建产物预览，不提供内联 HTML */
    public PreviewVO preview(Long appId) {
        return preview(appId, false);
    }

    /**
     * 预览：内联 HTML；{@code visualEdit=true} 时在返回前注入选择脚本（仅工作台使用，
     * 详情页等只读预览不注入）。只改内存响应，落盘源码不变。
     */
    public PreviewVO preview(Long appId, boolean visualEdit) {
        Long userId = requireLoginUserId();
        App app = getOwnedApp(userId, appId);
        ThrowUtils.throwIf(AppGenerationTypeEnum.VUE.getCode().equals(app.getCodeGenType()),
                ErrorCode.PARAMS_ERROR, "工程项目请使用构建产物预览接口");
        String html = appCodeStorage.buildInlineHtml(app.getCodeGenType(), appId);
        if (visualEdit) {
            html = visualEditHtmlInjector.inject(html);
        }
        return new PreviewVO(html);
    }

    /** 源码：原始文件列表（归属校验后读取，受控接口）；工程项目返回递归全部工程源码 */
    public List<AppFileVO> source(Long appId) {
        Long userId = requireLoginUserId();
        App app = getOwnedApp(userId, appId);
        if (AppGenerationTypeEnum.VUE.getCode().equals(app.getCodeGenType())) {
            return projectCodeStorage.readAllFiles(appId).stream()
                    .map(f -> new AppFileVO(f.path(), f.content()))
                    .toList();
        }
        return appCodeStorage.readFiles(app.getCodeGenType(), appId).stream()
                .map(f -> new AppFileVO(f.path(), f.content()))
                .toList();
    }

    /**
     * 下载源码：仅创建者本人可下载；打包应用原始生成目录（非构建/部署产物），
     * 过滤 node_modules / dist / build / 隐藏文件后返回 ZIP 文件信息。
     */
    public AppCodeDownloadService.DownloadFile download(Long appId) {
        Long userId = requireLoginUserId();
        App app = getOwnedApp(userId, appId);
        return appCodeDownloadService.zip(app);
    }

    /**
     * 分页查询自己的应用列表（appName 模糊匹配，deployed 可选按上线状态过滤，每页 1~20 条，id 倒序）
     *
     * @param deployed true-仅已上线（deployStatus=DEPLOYED）；false-仅未上线；null-全部
     */
    public PageResult<AppInfoVO> listMine(String appName, Boolean deployed, long pageNum, long pageSize) {
        Long userId = requireLoginUserId();
        checkUserPage(pageNum, pageSize);
        LambdaQueryWrapper<App> qw = new LambdaQueryWrapper<App>()
                .eq(App::getUserId, userId)
                .eq(App::getDeleted, 0)
                .like(StrUtil.isNotBlank(appName), App::getAppName, StrUtil.trim(appName));
        if (deployed != null) {
            String deployedCode = DeployStatusEnum.DEPLOYED.getCode();
            if (deployed) {
                qw.eq(App::getDeployStatus, deployedCode);
            } else {
                qw.and(w -> w.ne(App::getDeployStatus, deployedCode).or().isNull(App::getDeployStatus));
            }
        }
        qw.orderByDesc(App::getId);
        Page<App> page = appMapper.selectPage(new Page<>(pageNum, pageSize), qw);
        return toPageResult(page);
    }

    /**
     * 我的作品统计（当前用户、未删除）：总数 / 已上线 / 未上线
     */
    public MyAppStatsVO myStats() {
        Long userId = requireLoginUserId();
        Long total = appMapper.selectCount(new LambdaQueryWrapper<App>()
                .eq(App::getUserId, userId)
                .eq(App::getDeleted, 0));
        Long deployed = appMapper.selectCount(new LambdaQueryWrapper<App>()
                .eq(App::getUserId, userId)
                .eq(App::getDeleted, 0)
                .eq(App::getDeployStatus, DeployStatusEnum.DEPLOYED.getCode()));
        long totalCount = total == null ? 0L : total;
        long deployedCount = deployed == null ? 0L : deployed;
        return new MyAppStatsVO(totalCount, deployedCount, Math.max(0L, totalCount - deployedCount));
    }

    /**
     * 分页查询精选应用列表（priority > 0，appName 模糊匹配，每页 1~20 条，priority 倒序）
     */
    public PageResult<AppInfoVO> listFeatured(String appName, long pageNum, long pageSize) {
        checkUserPage(pageNum, pageSize);
        LambdaQueryWrapper<App> qw = new LambdaQueryWrapper<App>()
                .gt(App::getPriority, 0)
                .eq(App::getDeleted, 0)
                .like(StrUtil.isNotBlank(appName), App::getAppName, StrUtil.trim(appName))
                .orderByDesc(App::getPriority)
                .orderByDesc(App::getId);
        Page<App> page = appMapper.selectPage(new Page<>(pageNum, pageSize), qw);
        return toPageResult(page);
    }

    // ==================== 管理端 ====================

    /**
     * 管理员删除任意应用（逻辑删除 + 置空 deployKey）
     */
    public void adminDelete(Long appId) {
        App app = getAnyApp(appId);
        int rows = appMapper.logicDeleteById(appId);
        ThrowUtils.throwIf(rows == 0, ErrorCode.NOT_FOUND_ERROR, "应用不存在");
        if (app != null) {
            log.info("管理员删除应用 id={}, 原所有者 userId={}", appId, app.getUserId());
            cleanupAfterDelete(app);
        }
    }

    /**
     * 管理员更新任意应用（应用名称 / 封面 / 优先级，字段为 null 表示不修改）
     */
    public void adminUpdate(Long appId, AppAdminUpdateDTO dto) {
        App app = getAnyApp(appId);
        ThrowUtils.throwIf(dto.getAppName() == null && dto.getCover() == null && dto.getPriority() == null,
                ErrorCode.PARAMS_ERROR, "至少提供一个待更新字段");
        if (dto.getAppName() != null) {
            ThrowUtils.throwIf(StrUtil.isBlank(dto.getAppName()), ErrorCode.PARAMS_ERROR, "应用名称不能为空");
            app.setAppName(dto.getAppName());
        }
        if (dto.getCover() != null) {
            String oldCover = app.getCover();
            String newCover = dto.getCover().isEmpty() ? null : dto.getCover();
            app.setCover(newCover);
            if (!Objects.equals(oldCover, newCover)) {
                deleteLocalCover(oldCover);
            }
        }
        if (dto.getPriority() != null) {
            // 需求第 11 项：设为精选的前提是应用已部署且可访问（取消精选 priority<=0 不校验）
            ThrowUtils.throwIf(dto.getPriority() > 0
                            && !DeployStatusEnum.DEPLOYED.getCode().equals(app.getDeployStatus()),
                    ErrorCode.DEPLOY_NOT_READY, "应用未部署，不能设为精选");
            app.setPriority(dto.getPriority());
        }
        app.setEditTime(LocalDateTime.now());
        appMapper.updateById(app);
    }

    /**
     * 管理员分页查询应用列表（支持除时间外任何字段精确查询，每页条数不限，id 倒序）
     */
    public PageResult<AppInfoVO> adminList(AppQueryDTO dto, long pageNum, long pageSize) {
        ThrowUtils.throwIf(pageNum < 1, ErrorCode.PARAMS_ERROR, "页码必须大于等于 1");
        ThrowUtils.throwIf(pageSize < 1, ErrorCode.PARAMS_ERROR, "每页条数必须大于等于 1");
        AppQueryDTO q = dto == null ? new AppQueryDTO() : dto;

        QueryWrapper<App> qw = new QueryWrapper<>();
        qw.eq(q.getId() != null, "id", q.getId());
        qw.eq(StrUtil.isNotBlank(q.getAppName()), "appName", q.getAppName());
        qw.eq(StrUtil.isNotBlank(q.getCover()), "cover", q.getCover());
        qw.eq(StrUtil.isNotBlank(q.getInitPrompt()), "initPrompt", q.getInitPrompt());
        qw.eq(StrUtil.isNotBlank(q.getCodeGenType()), "codeGenType", q.getCodeGenType());
        qw.eq(StrUtil.isNotBlank(q.getDeployKey()), "deployKey", q.getDeployKey());
        qw.eq(StrUtil.isNotBlank(q.getDeployStatus()), "deployStatus", q.getDeployStatus());
        qw.eq(q.getPriority() != null, "priority", q.getPriority());
        qw.eq(q.getUserId() != null, "userId", q.getUserId());
        qw.eq(q.getIsDelete() != null, "isDelete", q.getIsDelete());
        qw.orderByDesc("id");

        Page<App> page = appMapper.selectPage(new Page<>(pageNum, pageSize), qw);
        return toPageResult(page);
    }

    /**
     * 管理员查看任意应用详情
     */
    public AppInfoVO adminDetail(Long appId) {
        return toInfoVO(getAnyApp(appId));
    }

    // ==================== 内部方法 ====================

    /** 解析生成形态：显式传入则校验合法性并沿用；未传则走 AI 智能路由（失败自动回退规则） */
    private String resolveCodeGenType(String requested, String prompt) {
        if (StrUtil.isNotBlank(requested)) {
            ThrowUtils.throwIf(AppGenerationTypeEnum.of(requested) == null,
                    ErrorCode.PARAMS_ERROR, "代码生成类型只能是 single、multi 或 vue");
            return requested;
        }
        AppGenerationTypeRouter.RouteDecision decision = typeRouter.route(prompt);
        log.info("未指定生成形态，自动判定为 {}（来源={}，理由={}）",
                decision.type().getCode(), decision.source(), decision.reason());
        return decision.type().getCode();
    }

    /** 用户归属校验：查不到 / 已删除 → 40400；非本人 → 40300 */
    private App getOwnedApp(Long userId, Long appId) {
        App app = appMapper.selectById(appId);
        ThrowUtils.throwIf(app == null || isDeleted(app), ErrorCode.NOT_FOUND_ERROR, "应用不存在");
        ThrowUtils.throwIf(!userId.equals(app.getUserId()), ErrorCode.NO_AUTH_ERROR, "无权访问该应用");
        return app;
    }

    /** 管理员查询：查不到 → 40400（允许查看已删除记录） */
    private App getAnyApp(Long appId) {
        App app = appMapper.selectById(appId);
        ThrowUtils.throwIf(app == null, ErrorCode.NOT_FOUND_ERROR, "应用不存在");
        return app;
    }

    /** 封面读写权限：所有者本人或管理员；不存在/已删除 → 40400，非本人且非管理员 → 40300 */
    private App getAccessibleApp(Long appId) {
        Long userId = requireLoginUserId();
        App app = appMapper.selectById(appId);
        ThrowUtils.throwIf(app == null || isDeleted(app), ErrorCode.NOT_FOUND_ERROR, "应用不存在");
        if (!userId.equals(app.getUserId()) && !ROLE_ADMIN.equals(UserContext.getUserRole())) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR, "无权操作该应用");
        }
        return app;
    }

    private Path resolveCoverDir() {
        return Paths.get(uploadDir, "cover").toAbsolutePath().normalize();
    }

    /** 删除本地存储的旧封面文件（仅处理本地上传路径；失败静默，不影响主流程） */
    private void deleteLocalCover(String coverUrl) {
        if (coverUrl == null || !coverUrl.startsWith(COVER_URL_PREFIX)) {
            return;
        }
        String filename = coverUrl.substring(COVER_URL_PREFIX.length());
        if (filename.isBlank() || filename.contains("/") || filename.contains("\\") || filename.contains("..")) {
            return;
        }
        try {
            Files.deleteIfExists(resolveCoverDir().resolve(filename));
        } catch (Exception e) {
            log.warn("清理旧封面文件失败: {}", coverUrl, e);
        }
    }

    private static String extractExtension(String filename) {
        if (StrUtil.isBlank(filename)) {
            return null;
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return null;
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** 按文件头魔数判断是否为允许的图片类型（jpg/png/gif/webp） */
    private static boolean isAllowedImageMagic(byte[] b) {
        if (b == null || b.length < 12) {
            return false;
        }
        // JPEG: FF D8 FF
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return true;
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return true;
        }
        // GIF: GIF87a / GIF89a
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8'
                && (b[4] == '7' || b[4] == '9') && b[5] == 'a') {
            return true;
        }
        // WEBP: RIFF....WEBP
        return b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }

    private static boolean isDeleted(App app) {
        return app.getDeleted() != null && app.getDeleted() == 1;
    }

    /** 删除应用后的联动清理：代码目录 + 构建目录 + 对话记录 + 部署目录；失败静默，不影响逻辑删除成功 */
    private void cleanupAfterDelete(App app) {
        try {
            appCodeStorage.delete(app.getCodeGenType(), app.getId());
        } catch (Exception e) {
            log.warn("清理应用代码目录失败 appId={}: {}", app.getId(), e.getMessage());
        }
        try {
            // 工程项目构建目录（dist + 构建日志）；对原生应用为 no-op
            appBuildStorage.delete(app.getId());
        } catch (Exception e) {
            log.warn("清理应用构建目录失败 appId={}: {}", app.getId(), e.getMessage());
        }
        try {
            // 工程项目源码目录（app-code/vue_{appId}）；对原生应用为 no-op
            if (AppGenerationTypeEnum.VUE.getCode().equals(app.getCodeGenType())) {
                projectCodeStorage.delete(app.getId());
            }
        } catch (Exception e) {
            log.warn("清理工程源码目录失败 appId={}: {}", app.getId(), e.getMessage());
        }
        try {
            chatMessageService.deleteByApp(app.getId());
        } catch (Exception e) {
            log.warn("清理应用对话记录失败 appId={}: {}", app.getId(), e.getMessage());
        }
        try {
            // 删除即下线：清理部署副本（deployKey 取自删除前的实体；logicDeleteById 已把库里的 deployKey 置空）
            if (StrUtil.isNotBlank(app.getDeployKey())) {
                appDeployStorage.removeDeploy(app.getDeployKey());
            }
        } catch (Exception e) {
            log.warn("清理应用部署目录失败 appId={}: {}", app.getId(), e.getMessage());
        }
        // 清理本地上传的封面图片（外部 URL 不处理，失败静默）
        deleteLocalCover(app.getCover());
    }

    /** 实体 → VO：补充部署访问链接（仅已部署时由配置 + deployKey 运行时拼出，不入库）与创建者信息 */
    private AppInfoVO toInfoVO(App app) {
        AppInfoVO vo = toBaseInfoVO(app);
        if (vo != null) {
            fillAuthors(List.of(vo));
        }
        return vo;
    }

    /** 实体 → VO（不含作者信息，供列表批量回填复用） */
    private AppInfoVO toBaseInfoVO(App app) {
        AppInfoVO vo = AppInfoVO.from(app);
        if (vo != null && DeployStatusEnum.DEPLOYED.getCode().equals(vo.getDeployStatus())
                && StrUtil.isNotBlank(vo.getDeployKey())) {
            String base = StrUtil.removeSuffix(deployPublicBaseUrl, "/");
            vo.setDeployUrl(base + "/" + vo.getDeployKey() + "/");
        }
        return vo;
    }

    /** 批量回填创建者昵称与头像（一次查库避免 N+1；已删除用户被逻辑删除过滤，保持为空） */
    private void fillAuthors(List<AppInfoVO> vos) {
        if (vos == null || vos.isEmpty()) {
            return;
        }
        Set<Long> userIds = vos.stream()
                .map(AppInfoVO::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (userIds.isEmpty()) {
            return;
        }
        Map<Long, User> userMap = userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a));
        for (AppInfoVO vo : vos) {
            User author = vo.getUserId() == null ? null : userMap.get(vo.getUserId());
            if (author != null) {
                vo.setUserName(author.getUserName());
                vo.setUserAvatar(author.getUserAvatar());
            }
        }
    }

    /** 生成 6 位英文数字 deployKey，查重重试；唯一索引兜底并发 */
    private String generateDeployKey() {
        for (int i = 0; i < 10; i++) {
            String key = RandomUtil.randomString(DEPLOY_KEY_CHARS, DEPLOY_KEY_LENGTH);
            Long count = appMapper.selectCount(new QueryWrapper<App>().eq("deployKey", key));
            if (count == null || count == 0) {
                return key;
            }
        }
        throw new BusinessException(ErrorCode.OPERATION_ERROR, "部署标识生成失败，请重试");
    }

    private void checkUserPage(long pageNum, long pageSize) {
        ThrowUtils.throwIf(pageNum < 1, ErrorCode.PARAMS_ERROR, "页码必须大于等于 1");
        ThrowUtils.throwIf(pageSize < 1 || pageSize > USER_PAGE_SIZE_MAX,
                ErrorCode.PARAMS_ERROR, "每页条数须为 1~" + USER_PAGE_SIZE_MAX);
    }

    private PageResult<AppInfoVO> toPageResult(Page<App> page) {
        List<AppInfoVO> records = page.getRecords().stream().map(this::toBaseInfoVO).toList();
        fillAuthors(records);
        return new PageResult<>(page.getTotal(), records);
    }

    private Long requireLoginUserId() {
        Long userId = UserContext.getUserId();
        ThrowUtils.throwIf(userId == null, ErrorCode.NOT_LOGIN_ERROR);
        return userId;
    }
}
