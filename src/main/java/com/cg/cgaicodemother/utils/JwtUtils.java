package com.cg.cgaicodemother.utils;

import cn.hutool.core.util.StrUtil;
import cn.hutool.jwt.JWT;
import cn.hutool.jwt.JWTUtil;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * JWT 工具（HS256）
 *
 * <p>Payload 仅包含 userId 与 exp（过期时间，秒级时间戳），角色不写入 Token，以数据库为准。
 */
@Component
public class JwtUtils {

    private static final String CLAIM_USER_ID = "userId";
    private static final String CLAIM_EXP = "exp";

    private final byte[] key;
    private final long expireSeconds;

    public JwtUtils(@Value("${jwt.secret}") String secret,
                    @Value("${jwt.expire-hours:168}") long expireHours) {
        this.key = secret.getBytes(StandardCharsets.UTF_8);
        this.expireSeconds = expireHours * 3600L;
    }

    /**
     * 签发 Token
     *
     * @param userId 用户 id
     * @return JWT 字符串
     */
    public String generateToken(Long userId) {
        long now = Instant.now().getEpochSecond();
        return JWT.create()
                .setPayload(CLAIM_USER_ID, userId)
                .setPayload(CLAIM_EXP, now + expireSeconds)
                .setKey(key)
                .sign();
    }

    /**
     * 解析并校验 Token，返回 userId；任何失败统一抛 40100
     *
     * @param token JWT 字符串
     * @return 用户 id
     */
    public Long parseUserId(String token) {
        if (StrUtil.isBlank(token)) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        try {
            JWT jwt = JWTUtil.parseToken(token.trim());
            if (!jwt.setKey(key).verify()) {
                throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
            }
            Object userIdObj = jwt.getPayload(CLAIM_USER_ID);
            Object expObj = jwt.getPayload(CLAIM_EXP);
            if (!(userIdObj instanceof Number) || !(expObj instanceof Number)) {
                throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
            }
            long exp = ((Number) expObj).longValue();
            if (exp <= Instant.now().getEpochSecond()) {
                throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
            }
            return ((Number) userIdObj).longValue();
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
    }
}
