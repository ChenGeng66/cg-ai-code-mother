package com.cg.cgaicodemother.interceptor;

import com.cg.cgaicodemother.context.UserContext;
import com.cg.cgaicodemother.entity.User;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.mapper.UserMapper;
import com.cg.cgaicodemother.service.SessionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 鉴权拦截器（对话历史模块方案 15 第六章）：从 JWT 验签改为 Redis 服务端会话校验。
 *
 * <p>每次请求解析 Authorization: Bearer <token> → 查 Redis 会话得到 userId → 按 userId 查库
 * （逻辑删除自动过滤）→ 角色仍以数据库为准 → 写入 UserContext。
 * Redis 异常由 SessionService 抛 50300（fail-closed，不放行）。
 */
@Component
public class SessionAuthInterceptor implements HandlerInterceptor {

    private static final String AUTH_HEADER = "Authorization";

    private final SessionService sessionService;
    private final UserMapper userMapper;

    public SessionAuthInterceptor(SessionService sessionService, UserMapper userMapper) {
        this.sessionService = sessionService;
        this.userMapper = userMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        String token = SessionService.extractBearerToken(request.getHeader(AUTH_HEADER));
        if (token == null) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        // Redis 异常 → 50300；会话不存在 / 已注销 / 已过期 → null → 40100
        Long userId = sessionService.resolveUserId(token);
        if (userId == null) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        // @TableLogic：selectById 自动带 isDelete = 0，被删用户立即视为未登录
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        UserContext.setUser(user);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
    }
}
