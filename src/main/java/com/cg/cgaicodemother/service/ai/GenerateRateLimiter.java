package com.cg.cgaicodemother.service.ai;

import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;
import java.util.UUID;

/**
 * 生成并发限流器（对话历史模块方案 15 6.4）：切到 Redis，多实例下同样生效。
 *
 * <p>每用户同时只允许 1 个生成任务：Key {@code rate:gen:{userId}}，Value 为随机 UUID；
 * 占用用 {@code SET key value NX EX ttl}，TTL 兜底防止进程崩溃导致永久锁死；
 * 释放用 Lua 比较 Value 后再删除，避免 TTL 过期后误删下一次任务的锁。
 * Redis 不可用时 fail-closed 抛 50300。
 *
 * <p>释放依赖当前线程 acquire 时记录的锁值（facade 在同一线程 acquire / release）；
 * 若 TTL 已过期且别的实例重新占锁，Lua 比较失败不会误删新锁。
 */
@Slf4j
@Component
public class GenerateRateLimiter {

    private static final String KEY_PREFIX = "rate:gen:";
    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redisTemplate;
    /** 锁 TTL（秒）：生成最大耗时 + 缓冲，防进程崩溃永久锁死 */
    private final long ttlSeconds;
    /** 当前线程持有的锁值（tryAcquire 成功写入，release 取出并清理） */
    private final ThreadLocal<String> currentLockValue = new ThreadLocal<>();

    public GenerateRateLimiter(StringRedisTemplate redisTemplate,
                               @Value("${ai.timeout-seconds:300}") long timeoutSeconds,
                               @Value("${ai.retry:2}") int maxRetry) {
        this.redisTemplate = redisTemplate;
        this.ttlSeconds = timeoutSeconds * (maxRetry + 1) + 60;
    }

    /**
     * 尝试获取生成许可；已有任务在跑返回 false。
     * Redis 异常 fail-closed 抛 50300。
     */
    public boolean tryAcquire(Long userId) {
        String key = KEY_PREFIX + userId;
        String value = UUID.randomUUID().toString();
        try {
            Boolean ok = redisTemplate.opsForValue()
                    .setIfAbsent(key, value, Duration.ofSeconds(ttlSeconds));
            if (Boolean.TRUE.equals(ok)) {
                currentLockValue.set(value);
                return true;
            }
            return false;
        } catch (RuntimeException e) {
            log.error("生成限流器 Redis 访问异常, userId={}", userId, e);
            throw new BusinessException(ErrorCode.SESSION_UNAVAILABLE);
        }
    }

    /**
     * 释放许可（finally 中调用）；Lua 比较锁值后删除，异常只记日志不掩盖业务结果。
     */
    public void release(Long userId) {
        String value = currentLockValue.get();
        currentLockValue.remove();
        if (value == null) {
            return;
        }
        String key = KEY_PREFIX + userId;
        try {
            redisTemplate.execute(RELEASE_SCRIPT, Collections.singletonList(key), value);
        } catch (RuntimeException e) {
            // 释放失败由 TTL 兜底，记录日志即可
            log.warn("释放生成限流锁失败 userId={}: {}", userId, e.getMessage());
        }
    }
}
