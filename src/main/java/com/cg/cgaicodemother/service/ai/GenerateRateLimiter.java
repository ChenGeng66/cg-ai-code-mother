package com.cg.cgaicodemother.service.ai;

import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 生成并发限流器（方案 05 第十二章）：单机 Docker，本地计数。
 *
 * <p>每用户同时只允许 1 个生成任务，超出返回 42900。抽象成组件，
 * 未来切 Redis 只需替换本类实现。
 */
@Component
public class GenerateRateLimiter {

    private final Set<Long> activeUsers = ConcurrentHashMap.newKeySet();

    /** 尝试获取生成许可；已有任务在跑返回 false */
    public boolean tryAcquire(Long userId) {
        return activeUsers.add(userId);
    }

    /** 释放许可（finally 中调用） */
    public void release(Long userId) {
        activeUsers.remove(userId);
    }
}
