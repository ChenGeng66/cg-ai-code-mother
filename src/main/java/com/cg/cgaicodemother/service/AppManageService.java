package com.cg.cgaicodemother.service;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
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
import com.cg.cgaicodemother.vo.AppFileVO;
import com.cg.cgaicodemother.vo.AppInfoVO;
import com.cg.cgaicodemother.vo.PreviewVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
    /** 默认生成模式 */
    private static final String DEFAULT_CODE_GEN_TYPE = AppGenerationTypeEnum.SINGLE.getCode();
    /** 默认应用名称 */
    private static final String DEFAULT_APP_NAME = "未命名应用";
    /** deployKey 字符集：大小写字母 + 数字 */
    private static final String DEPLOY_KEY_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    /** deployKey 长度 */
    private static final int DEPLOY_KEY_LENGTH = 6;

    private final AppMapper appMapper;
    private final UserMapper userMapper;
    private final AppCodeStorage appCodeStorage;
    private final ChatMessageService chatMessageService;
    private final AppDeployStorage appDeployStorage;
    private final String deployPublicBaseUrl;

    public AppManageService(AppMapper appMapper,
                            UserMapper userMapper,
                            AppCodeStorage appCodeStorage,
                            ChatMessageService chatMessageService,
                            AppDeployStorage appDeployStorage,
                            @Value("${deploy.public-base-url:http://localhost:8090}") String deployPublicBaseUrl) {
        this.appMapper = appMapper;
        this.userMapper = userMapper;
        this.appCodeStorage = appCodeStorage;
        this.chatMessageService = chatMessageService;
        this.appDeployStorage = appDeployStorage;
        this.deployPublicBaseUrl = deployPublicBaseUrl;
    }

    // ==================== 用户端 ====================

    /**
     * 创建应用：initPrompt 必填；appName / codeGenType 可选并补默认值；生成唯一 deployKey
     */
    public AppInfoVO create(AppCreateDTO dto) {
        Long userId = requireLoginUserId();
        String prompt = dto.getInitPrompt();
        ThrowUtils.throwIf(StrUtil.isBlank(prompt), ErrorCode.PARAMS_ERROR, "初始化 prompt 不能为空");

        String codeGenType = StrUtil.isBlank(dto.getCodeGenType()) ? DEFAULT_CODE_GEN_TYPE : dto.getCodeGenType();
        ThrowUtils.throwIf(AppGenerationTypeEnum.of(codeGenType) == null,
                ErrorCode.PARAMS_ERROR, "代码生成类型只能是 single 或 multi");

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

    /** 预览：内联 HTML（归属校验后读取，受控接口） */
    public PreviewVO preview(Long appId) {
        Long userId = requireLoginUserId();
        App app = getOwnedApp(userId, appId);
        return new PreviewVO(appCodeStorage.buildInlineHtml(app.getCodeGenType(), appId));
    }

    /** 源码：原始文件列表（归属校验后读取，受控接口） */
    public List<AppFileVO> source(Long appId) {
        Long userId = requireLoginUserId();
        App app = getOwnedApp(userId, appId);
        return appCodeStorage.readFiles(app.getCodeGenType(), appId).stream()
                .map(f -> new AppFileVO(f.path(), f.content()))
                .toList();
    }

    /**
     * 分页查询自己的应用列表（appName 模糊匹配，每页 1~20 条，id 倒序）
     */
    public PageResult<AppInfoVO> listMine(String appName, long pageNum, long pageSize) {
        Long userId = requireLoginUserId();
        checkUserPage(pageNum, pageSize);
        LambdaQueryWrapper<App> qw = new LambdaQueryWrapper<App>()
                .eq(App::getUserId, userId)
                .eq(App::getDeleted, 0)
                .like(StrUtil.isNotBlank(appName), App::getAppName, StrUtil.trim(appName))
                .orderByDesc(App::getId);
        Page<App> page = appMapper.selectPage(new Page<>(pageNum, pageSize), qw);
        return toPageResult(page);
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
            app.setCover(dto.getCover().isEmpty() ? null : dto.getCover());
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

    private static boolean isDeleted(App app) {
        return app.getDeleted() != null && app.getDeleted() == 1;
    }

    /** 删除应用后的联动清理：代码目录 + 对话记录 + 部署目录；失败静默，不影响逻辑删除成功 */
    private void cleanupAfterDelete(App app) {
        try {
            appCodeStorage.delete(app.getCodeGenType(), app.getId());
        } catch (Exception e) {
            log.warn("清理应用代码目录失败 appId={}: {}", app.getId(), e.getMessage());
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
