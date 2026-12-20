package com.cg.cgaicodemother.interceptor;

import cn.hutool.core.util.StrUtil;
import com.cg.cgaicodemother.context.UserContext;
import com.cg.cgaicodemother.entity.User;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.mapper.UserMapper;
import com.cg.cgaicodemother.utils.JwtUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 鉴权拦截器
 *
 * <p>每次请求解析 Authorization: Bearer <token> → 校验 JWT → 按 userId 查库
 * （逻辑删除自动过滤）→ 角色以数据库为准 → 写入 UserContext。
 */
@Component
public class JwtAuthInterceptor implements HandlerInterceptor {

    private static final String AUTH_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtUtils jwtUtils;
    private final UserMapper userMapper;

    public JwtAuthInterceptor(JwtUtils jwtUtils, UserMapper userMapper) {
        this.jwtUtils = jwtUtils;
        this.userMapper = userMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        String authorization = request.getHeader(AUTH_HEADER);
        if (StrUtil.isBlank(authorization) || !authorization.startsWith(BEARER_PREFIX)) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        String token = authorization.substring(BEARER_PREFIX.length()).trim();
        Long userId = jwtUtils.parseUserId(token);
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
