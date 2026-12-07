package com.hengbao.common.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.jwt.proc.BadJWTException;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import java.text.ParseException;
import java.time.Duration;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * 签发和校验会话 JWT，并通过 Redis 维护会话有效期和注销状态。
 * @author pigzhu
 */
@Service
public class SessionService {
    private static final String SESSION_PREFIX = "hengbao:erp4:session:";
    private static final String ISSUER = "hengbao-erp4";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final int MAX_TOKEN_LENGTH = 4096;

    private final StringRedisTemplate redis;
    private final Duration timeout;
    private final JWSHeader signingHeader;
    private final MACSigner signer;
    private final MACVerifier signatureVerifier;
    private final DefaultJWTClaimsVerifier<SecurityContext> claimsVerifier;

    /**
     * 初始化 Redis 会话存储及 JWT 签名和校验组件。
     * @param redis Redis 字符串操作模板
     * @param timeout 会话空闲有效期
     * @param secret Base64 编码的 JWT 签名密钥
     * @throws IllegalArgumentException 密钥格式无效或长度不足
     */
    public SessionService(StringRedisTemplate redis, @Value("${erp.session.timeout}") Duration timeout,
                          @Value("${erp.session.secret}") String secret) {
        this.redis = redis;
        this.timeout = timeout;
        byte[] key = Base64.getDecoder().decode(secret);
        signingHeader = new JWSHeader(key.length >= 64 ? JWSAlgorithm.HS512
                : key.length >= 48 ? JWSAlgorithm.HS384 : JWSAlgorithm.HS256);
        try {
            signer = new MACSigner(key);
            signatureVerifier = new MACVerifier(key);
        } catch (JOSEException exception) {
            throw new IllegalArgumentException("JWT_SECRET must decode to at least 32 bytes", exception);
        }
        claimsVerifier = new DefaultJWTClaimsVerifier<>(new JWTClaimsSet.Builder().issuer(ISSUER).build(), Set.of("jti"));
        claimsVerifier.setMaxClockSkew(0);
    }

    /**
     * 为用户签发会话 JWT，并写入带有效期的 Redis 会话。
     * @param userId 用户 ID
     * @return 签名后的 JWT 字符串
     */
    public String create(long userId) {
        String sessionId = UUID.randomUUID().toString();
        SignedJWT token = new SignedJWT(signingHeader, new JWTClaimsSet.Builder().issuer(ISSUER).jwtID(sessionId).build());
        try {
            token.sign(signer);
        } catch (JOSEException exception) {
            throw new IllegalStateException("Unable to sign session token", exception);
        }
        redis.opsForValue().set(SESSION_PREFIX + sessionId, Long.toString(userId), timeout);
        return token.serialize();
    }

    /**
     * 校验 Bearer JWT 并刷新有效 Redis 会话的空闲有效期。
     * @param authorization HTTP Authorization 请求头
     * @return 有效会话，无效或已过期时为 null
     */
    public Session find(String authorization) {
        if (authorization == null || !authorization.startsWith(BEARER_PREFIX)
                || authorization.length() > BEARER_PREFIX.length() + MAX_TOKEN_LENGTH) {
            return null;
        }
        String sessionId;
        try {
            SignedJWT token = SignedJWT.parse(authorization.substring(BEARER_PREFIX.length()));
            if (!signingHeader.getAlgorithm().equals(token.getHeader().getAlgorithm())
                    || token.getHeader().getCustomParam("zip") != null || !token.verify(signatureVerifier)) {
                return null;
            }
            JWTClaimsSet claims = token.getJWTClaimsSet();
            claimsVerifier.verify(claims, null);
            sessionId = claims.getJWTID();
            if (sessionId == null || !UUID.fromString(sessionId).toString().equals(sessionId)) {
                return null;
            }
        } catch (ParseException | JOSEException | BadJWTException | IllegalArgumentException exception) {
            return null;
        }
        String userId = redis.opsForValue().getAndExpire(SESSION_PREFIX + sessionId, timeout);
        return userId == null ? null : new Session(sessionId, Long.parseLong(userId));
    }

    /**
     * 删除指定 Redis 会话，使对应令牌失效。
     * @param sessionId 会话标识
     */
    public void delete(String sessionId) {
        redis.delete(SESSION_PREFIX + sessionId);
    }

    /**
     * 保存 Redis 会话标识及关联的用户 ID。
     * @author pigzhu
     */
    public record Session(String id, long userId) {}
}
