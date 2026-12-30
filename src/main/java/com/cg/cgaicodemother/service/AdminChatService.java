package com.cg.cgaicodemother.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cg.cgaicodemother.common.PageResult;
import com.cg.cgaicodemother.entity.App;
import com.cg.cgaicodemother.entity.ChatMessage;
import com.cg.cgaicodemother.entity.User;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.exception.ThrowUtils;
import com.cg.cgaicodemother.mapper.AppMapper;
import com.cg.cgaicodemother.mapper.ChatMessageMapper;
import com.cg.cgaicodemother.mapper.UserMapper;
import com.cg.cgaicodemother.vo.AdminChatMessageVO;
import com.cg.cgaicodemother.vo.ChatHistoryVO;
import cn.hutool.core.util.StrUtil;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 管理端对话历史服务（对话历史模块方案 15 第七章）：只读查询，不提供修改 / 删除单条消息。
 */
@Service
public class AdminChatService {

    /** 管理端全局列表每页上限 */
    private static final long MAX_PAGE_SIZE = 100;

    private final ChatMessageMapper chatMessageMapper;
    private final AppMapper appMapper;
    private final UserMapper userMapper;
    private final ChatMessageService chatMessageService;

    public AdminChatService(ChatMessageMapper chatMessageMapper,
                            AppMapper appMapper,
                            UserMapper userMapper,
                            ChatMessageService chatMessageService) {
        this.chatMessageMapper = chatMessageMapper;
        this.appMapper = appMapper;
        this.userMapper = userMapper;
        this.chatMessageService = chatMessageService;
    }

    /**
     * 全局消息列表：按 id 倒序分页，支持按应用 id 精确 / 应用名称模糊筛选，批量回填应用与创建者信息。
     */
    public PageResult<AdminChatMessageVO> listMessages(Long appId, String appName, long pageNum, long pageSize) {
        ThrowUtils.throwIf(pageNum < 1, ErrorCode.PARAMS_ERROR, "页码必须大于等于 1");
        ThrowUtils.throwIf(pageSize < 1 || pageSize > MAX_PAGE_SIZE,
                ErrorCode.PARAMS_ERROR, "每页条数须为 1~" + MAX_PAGE_SIZE);

        // appName 模糊筛选：先查 app 表得 appId 集合；空集合直接返回空页
        String keyword = StrUtil.trim(appName);
        List<Long> nameMatchedAppIds = null;
        if (StrUtil.isNotBlank(keyword)) {
            nameMatchedAppIds = appMapper.selectList(new LambdaQueryWrapper<App>()
                            .select(App::getId)
                            .like(App::getAppName, keyword))
                    .stream()
                    .map(App::getId)
                    .toList();
            if (nameMatchedAppIds.isEmpty()) {
                return new PageResult<>(0, List.of());
            }
        }

        LambdaQueryWrapper<ChatMessage> qw = new LambdaQueryWrapper<ChatMessage>()
                .orderByDesc(ChatMessage::getId);
        if (appId != null) {
            if (nameMatchedAppIds != null && !nameMatchedAppIds.contains(appId)) {
                return new PageResult<>(0, List.of());
            }
            qw.eq(ChatMessage::getAppId, appId);
        } else if (nameMatchedAppIds != null) {
            qw.in(ChatMessage::getAppId, nameMatchedAppIds);
        }

        Page<ChatMessage> page = chatMessageMapper.selectPage(new Page<>(pageNum, pageSize), qw);
        List<ChatMessage> records = page.getRecords();
        chatMessageService.collapseStale(records);

        // 批量回填应用名与创建者账号 / 昵称，避免 N+1
        Set<Long> appIds = records.stream()
                .map(ChatMessage::getAppId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, App> appMap = appIds.isEmpty() ? Map.of()
                : appMapper.selectBatchIds(appIds).stream()
                .collect(Collectors.toMap(App::getId, Function.identity(), (a, b) -> a));
        Set<Long> ownerIds = appMap.values().stream()
                .map(App::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, User> userMap = ownerIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(ownerIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a));

        List<AdminChatMessageVO> list = records.stream()
                .map(msg -> toVO(msg, appMap, userMap))
                .toList();
        return new PageResult<>(page.getTotal(), list);
    }

    /**
     * 查看指定应用的对话历史（只读，游标分页，时间正序）。
     * 应用不存在 / 已逻辑删除 → 40400（已删应用的消息已物理删除）。
     */
    public ChatHistoryVO listAppMessages(Long appId, Long lastId, Integer size) {
        App app = appMapper.selectById(appId);
        ThrowUtils.throwIf(app == null || (app.getDeleted() != null && app.getDeleted() == 1),
                ErrorCode.NOT_FOUND_ERROR, "应用不存在");
        return chatMessageService.listPage(appId, lastId, size);
    }

    private AdminChatMessageVO toVO(ChatMessage message, Map<Long, App> appMap, Map<Long, User> userMap) {
        AdminChatMessageVO vo = new AdminChatMessageVO();
        vo.setId(message.getId());
        vo.setAppId(message.getAppId());
        vo.setRole(message.getRole());
        vo.setContent(message.getContent());
        vo.setStatus(message.getStatus());
        vo.setToolCalls(com.cg.cgaicodemother.utils.ToolCallJsonUtils.parse(message.getToolCalls()));
        vo.setVisualSelection(com.cg.cgaicodemother.utils.VisualSelectionJsonUtils.parse(message.getVisualSelection()));
        vo.setCreateTime(message.getCreateTime());
        App app = message.getAppId() == null ? null : appMap.get(message.getAppId());
        if (app != null) {
            vo.setAppName(app.getAppName());
            vo.setOwnerUserId(app.getUserId());
            User owner = app.getUserId() == null ? null : userMap.get(app.getUserId());
            if (owner != null) {
                vo.setOwnerAccount(owner.getUserAccount());
                vo.setOwnerName(owner.getUserName());
            }
        }
        return vo;
    }
}
