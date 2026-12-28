package com.cg.cgaicodemother.service.project;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

/**
 * 构建产物预览签名 token 服务（方案 18 5.2.2）：HMAC-SHA256 短时 token，绑定 appId 与 buildTime。
 *
 * <pre>
 *   payload = "{appId}.{buildTimeEpochSeconds}.{expEpochSeconds}"
 *   sign    = Base64URL( HMAC-SHA256(payload, preview.secret) )   // 无填充
 *   token   = "{expEpochSeconds}.{sign}"
 * </pre>
 *
 * <p>重新构建后 buildTime 变化 → 旧 token 签名不再匹配自动失效；token 不入库、不写日志。
 */
@Service
public class PreviewTokenService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final byte[] secretBytes;
    private final long ttlSeconds;

    public PreviewTokenService(@Value("${preview.secret:cg-preview-dev-secret-change-me}") String secret,
                               @Value("${preview.token-ttl-minutes:120}") long ttlMinutes) {
        this.secretBytes = (secret == null ? "" : secret).getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = Math.max(1, ttlMinutes) * 60L;
    }

    /**
     * 签发预览 token。
     *
     * @param appId                 应用 id
     * @param buildTimeEpochSeconds 当前 buildTime 的 epoch 秒（参与签名，重建后旧 token 失效）
     */
    public IssuedToken issue(Long appId, long buildTimeEpochSeconds) {
        long exp = Instant.now().getEpochSecond() + ttlSeconds;
        String signature = sign(appId, buildTimeEpochSeconds, exp);
        return new IssuedToken(exp + "." + signature, exp);
    }

    /**
     * 解析 token：格式非法或已过期返回 null（对应预览服务 401）。
     */
    public TokenPayload parse(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        int dot = token.indexOf('.');
        if (dot <= 0 || dot == token.length() - 1 || token.indexOf('.', dot + 1) >= 0) {
            return null;
        }
        String expPart = token.substring(0, dot);
        String signature = token.substring(dot + 1);
        long exp;
        try {
            exp = Long.parseLong(expPart);
        } catch (NumberFormatException e) {
            return null;
        }
        if (exp < Instant.now().getEpochSecond()) {
            return null;
        }
        return new TokenPayload(exp, signature);
    }

    /**
     * 校验签名（常量时间比较）：以 DB 当前 buildTime 重算 payload 签名。
     */
    public boolean verifySignature(Long appId, long buildTimeEpochSeconds, TokenPayload payload) {
        if (payload == null || payload.signature() == null) {
            return false;
        }
        String expected = sign(appId, buildTimeEpochSeconds, payload.exp());
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII),
                payload.signature().getBytes(StandardCharsets.US_ASCII));
    }

    private String sign(Long appId, long buildTimeEpochSeconds, long exp) {
        String payload = appId + "." + buildTimeEpochSeconds + "." + exp;
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secretBytes, HMAC_ALGORITHM));
            byte[] raw = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        } catch (Exception e) {
            throw new IllegalStateException("预览 token 签名失败", e);
        }
    }

    /** 签发结果（token 与过期 epoch 秒） */
    public record IssuedToken(String token, long expiresAt) {
    }

    /** token 解析结果（过期时间 + 签名） */
    public record TokenPayload(long exp, String signature) {
    }
}
