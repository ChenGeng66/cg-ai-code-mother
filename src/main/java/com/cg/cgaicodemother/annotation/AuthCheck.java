package com.cg.cgaicodemother.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 角色校验注解：标注在接口方法上，要求当前登录用户具备 mustRole 指定角色
 *
 * <p>由 {@link com.cg.cgaicodemother.aop.AuthCheckAspect} 统一拦截校验，不满足返回 40300。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface AuthCheck {

    /** 必须具备的角色，如 "admin" */
    String mustRole() default "user";
}
