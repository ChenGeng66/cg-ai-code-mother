package com.cg.cgaicodemother.service;

import cn.hutool.core.util.StrUtil;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;

/**
 * 分布式会话服务（对话历史模块方案 15 第六章）：Redis 是会话唯一权威。
 *
 * <p>Key：{@code auth:session:{token}} → Value：userId（十进制字符串），TTL 固定（默认 7 天，不续期）。
 * Token 为 256bit 随机不透明字符串（Base64 URL 无填充，43 字符），仍通过 Authorization: Bearer 传递。
 * 多端并存：每次登录生成独立 key，注销只删当前 token；Redis 故障 fail-closed，统一抛 50300。
 */
@Slf4j
@Service
public class SessionService {

    private static final String KEY_PREFIX = "auth:session:";
    private static final String BEARER_PREFIX = "Bearer ";
    /** Token 随机字节数：256bit */
    private static final int TOKEN_BYTES = 32;

    private final SecureRandom secureRandom = new SecureRandom();
    private final StringRedisTemplate redisTemplate;
    /** 会话有效期（小时），默认 168（7 天），固定不续期 */
    private final long expireHours;

    public SessionService(StringRedisTemplate redisTemplate,
                          @Value("${session.expire-hours:168}") long expireHours) {
        this.redisTemplate = redisTemplate;
        this.expireHours = expireHours;
    }

    /**
     * 创建会话：生成随机 token 并写入 Redis（TTL 固定 expireHours）。
     * Redis 不可用时 fail-closed，抛 50300，不签发 token。
     */
    public String createSession(Long userId) {
        String token = generateToken();
        try {
            redisTemplate.opsForValue().set(KEY_PREFIX + token, String.valueOf(userId),
                    Duration.ofHours(expireHours));
        } catch (RuntimeException e) {
            log.error("创建会话失败（Redis 不可用）, userId={}", userId, e);
            throw new BusinessException(ErrorCode.SESSION_UNAVAILABLE);
        }
        return token;
    }

    /**
     * 解析 token 得到 userId。
     *
     * @return userId；会话不存在 / 已注销 / 已过期返回 null
     * @throws BusinessException 50300 Redis 访问异常（fail-closed，不当作未登录以免前端误清登录态）
     */
    public Long resolveUserId(String token) {
        if (StrUtil.isBlank(token)) {
            return null;
        }
        String value;
        try {
            value = redisTemplate.opsForValue().get(KEY_PREFIX + token.trim());
        } catch (RuntimeException e) {
            log.error("查询会话失败（Redis 不可用）", e);
            throw new BusinessException(ErrorCode.SESSION_UNAVAILABLE);
        }
        if (StrUtil.isBlank(value)) {
            return null;
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            log.warn("会话内容非法（无法解析 userId）, value={}", value);
            return null;
        }
    }

    /**
     * 删除会话（注销）：幂等，key 不存在也成功；Redis 异常 fail-closed 抛 50300。
     */
    public void removeSession(String token) {
        if (StrUtil.isBlank(token)) {
            return;
        }
        try {
            redisTemplate.delete(KEY_PREFIX + token.trim());
        } catch (RuntimeException e) {
            log.error("删除会话失败（Redis 不可用）", e);
            throw new BusinessException(ErrorCode.SESSION_UNAVAILABLE);
        }
    }

    /**
     * 从 Authorization 头提取 Bearer token；缺失 / 格式不对返回 null。
     */
    public static String extractBearerToken(String authorizationHeader) {
        if (StrUtil.isBlank(authorizationHeader) || !authorizationHeader.startsWith(BEARER_PREFIX)) {
            return null;
        }
        String token = authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        return token.isEmpty() ? null : token;
    }

    /** 生成 256bit 随机 token（Base64 URL 无填充，43 字符） */
    private String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
