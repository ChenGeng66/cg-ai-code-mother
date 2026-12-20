package com.cg.cgaicodemother.context;

import com.cg.cgaicodemother.entity.User;

/**
 * 当前登录用户上下文（ThreadLocal，按请求隔离）
 *
 * <p>由鉴权拦截器在 preHandle 中写入、afterCompletion 中清理。
 */
public class UserContext {

    private static final ThreadLocal<User> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void setUser(User user) {
        HOLDER.set(user);
    }

    public static User getUser() {
        return HOLDER.get();
    }

    public static Long getUserId() {
        User user = HOLDER.get();
        return user == null ? null : user.getId();
    }

    public static String getUserRole() {
        User user = HOLDER.get();
        return user == null ? null : user.getUserRole();
    }

    public static void clear() {
        HOLDER.remove();
    }
}
