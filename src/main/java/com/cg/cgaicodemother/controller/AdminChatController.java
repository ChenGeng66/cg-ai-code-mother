package com.cg.cgaicodemother.controller;

import com.cg.cgaicodemother.annotation.AuthCheck;
import com.cg.cgaicodemother.common.PageResult;
import com.cg.cgaicodemother.common.Result;
import com.cg.cgaicodemother.service.AdminChatService;
import com.cg.cgaicodemother.vo.AdminChatMessageVO;
import com.cg.cgaicodemother.vo.ChatHistoryVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端对话历史接口（对话历史模块方案 15 第七章）：仅管理员可用、只读。
 *
 * <p>全局消息按时间降序分页（支持按应用 id / 应用名称筛选）；
 * 指定应用历史复用游标分页（时间正序）。不提供修改 / 删除单条消息接口。
 */
@RestController
@RequestMapping("/admin/chat")
public class AdminChatController {

    private final AdminChatService adminChatService;

    public AdminChatController(AdminChatService adminChatService) {
        this.adminChatService = adminChatService;
    }

    /** 全局消息列表（时间降序分页） */
    @GetMapping("/messages")
    @AuthCheck(mustRole = "admin")
    public Result<PageResult<AdminChatMessageVO>> messages(
            @RequestParam(required = false) Long appId,
            @RequestParam(required = false) String appName,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize) {
        return Result.success(adminChatService.listMessages(appId, appName, pageNum, pageSize));
    }

    /** 查看指定应用对话历史（只读游标分页，时间正序） */
    @GetMapping("/{appId}/messages")
    @AuthCheck(mustRole = "admin")
    public Result<ChatHistoryVO> appMessages(@PathVariable Long appId,
                                             @RequestParam(required = false) Long lastId,
                                             @RequestParam(required = false, defaultValue = "10") Integer size) {
        return Result.success(adminChatService.listAppMessages(appId, lastId, size));
    }
}
