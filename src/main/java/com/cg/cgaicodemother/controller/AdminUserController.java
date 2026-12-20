package com.cg.cgaicodemother.controller;

import com.cg.cgaicodemother.annotation.AuthCheck;
import com.cg.cgaicodemother.common.PageResult;
import com.cg.cgaicodemother.common.Result;
import com.cg.cgaicodemother.service.UserService;
import com.cg.cgaicodemother.vo.UserVO;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户管理接口（仅管理员可用）
 */
@RestController
@RequestMapping("/admin/user")
public class AdminUserController {

    private final UserService userService;

    public AdminUserController(UserService userService) {
        this.userService = userService;
    }

    /** 搜索/分页用户列表 */
    @GetMapping("/list")
    @AuthCheck(mustRole = "admin")
    public Result<PageResult<UserVO>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String userRole,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize) {
        return Result.success(userService.listUsers(keyword, userRole, pageNum, pageSize));
    }

    /** 删除普通用户（逻辑删除） */
    @DeleteMapping("/{id}")
    @AuthCheck(mustRole = "admin")
    public Result<Boolean> delete(@PathVariable Long id) {
        userService.deleteUser(id);
        return Result.success(true);
    }
}
