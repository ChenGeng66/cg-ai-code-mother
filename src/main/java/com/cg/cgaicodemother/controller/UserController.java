package com.cg.cgaicodemother.controller;

import com.cg.cgaicodemother.common.Result;
import com.cg.cgaicodemother.dto.UserLoginDTO;
import com.cg.cgaicodemother.dto.UserRegisterDTO;
import com.cg.cgaicodemother.dto.UserUpdateDTO;
import com.cg.cgaicodemother.service.SessionService;
import com.cg.cgaicodemother.service.UserService;
import com.cg.cgaicodemother.vo.LoginVO;
import com.cg.cgaicodemother.vo.UserVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 用户模块接口（路径不加 /api，context-path 已为 /api）
 */
@RestController
@RequestMapping("/user")
public class UserController {

    private final UserService userService;
    private final SessionService sessionService;

    public UserController(UserService userService, SessionService sessionService) {
        this.userService = userService;
        this.sessionService = sessionService;
    }

    /** 注册（公开） */
    @PostMapping("/register")
    public Result<UserVO> register(@Valid @RequestBody UserRegisterDTO dto) {
        return Result.success(userService.register(dto));
    }

    /** 登录（公开） */
    @PostMapping("/login")
    public Result<LoginVO> login(@Valid @RequestBody UserLoginDTO dto) {
        return Result.success(userService.login(dto));
    }

    /** 获取当前登录用户（需登录） */
    @GetMapping("/current")
    public Result<UserVO> current() {
        return Result.success(userService.getCurrentUser());
    }

    /** 注销（需登录）：删除当前 token 对应的 Redis 会话，旧 token 立即失效（幂等） */
    @PostMapping("/logout")
    public Result<Boolean> logout(HttpServletRequest request) {
        String token = SessionService.extractBearerToken(request.getHeader("Authorization"));
        sessionService.removeSession(token);
        return Result.success(true);
    }

    /** 修改个人资料（需登录） */
    @PostMapping("/update")
    public Result<UserVO> update(@Valid @RequestBody UserUpdateDTO dto) {
        return Result.success(userService.updateProfile(dto));
    }

    /** 上传头像（需登录，multipart 字段名 file） */
    @PostMapping("/avatar")
    public Result<String> uploadAvatar(@RequestParam("file") MultipartFile file) {
        return Result.success(userService.uploadAvatar(file));
    }
}
