package com.cg.cgaicodemother.aop;

import cn.hutool.core.util.StrUtil;
import com.cg.cgaicodemother.annotation.AuthCheck;
import com.cg.cgaicodemother.context.UserContext;
import com.cg.cgaicodemother.entity.User;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.stereotype.Component;

/**
 * 角色校验切面：读取 UserContext 中当前用户角色与 @AuthCheck.mustRole 比对
 */
@Aspect
@Component
public class AuthCheckAspect {

    @Before("@annotation(authCheck)")
    public void doBefore(JoinPoint joinPoint, AuthCheck authCheck) {
        String mustRole = authCheck.mustRole();
        if (StrUtil.isBlank(mustRole)) {
            return;
        }
        User user = UserContext.getUser();
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        if (!mustRole.equals(user.getUserRole())) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
    }
}
