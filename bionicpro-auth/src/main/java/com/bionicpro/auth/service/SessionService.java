package com.bionicpro.auth.service;

import com.bionicpro.auth.config.AppProperties;
import com.bionicpro.auth.model.TokenBundle;
import com.bionicpro.auth.model.TokenResponse;
import com.bionicpro.auth.util.CryptoUtil;
import com.bionicpro.auth.util.JwtUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

/**
 * Owns the server side session and the encrypted token bundle.
 * Redis is the distributed cache, every value tied to a session is stored encrypted.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionService {

    private static final String SESSION_PREFIX = "sess:";
    private static final String PKCE_PREFIX = "pkce:";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redis;
    private final CryptoUtil crypto;
    private final ObjectMapper mapper;
    private final AppProperties props;
    private final KeycloakTokenService keycloak;

    // ---- PKCE handshake state (short lived) ----

    public void savePkce(String state, String codeVerifier) {
        redis.opsForValue().set(PKCE_PREFIX + state, codeVerifier, Duration.ofMinutes(5));
    }

    public Optional<String> consumePkce(String state) {
        String key = PKCE_PREFIX + state;
        String v = redis.opsForValue().get(key);
        if (v != null) {
            redis.delete(key);
        }
        return Optional.ofNullable(v);
    }

    // ---- sessions ----

    public String createSession(TokenResponse tokens) {
        TokenBundle bundle = toBundle(tokens);
        String sid = newSessionId();
        store(sid, bundle);
        log.debug("Created session {} for user {}", sid, bundle.getPreferredUsername());
        return sid;
    }

    public Optional<TokenBundle> read(String sid) {
        if (sid == null) {
            return Optional.empty();
        }
        String enc = redis.opsForValue().get(SESSION_PREFIX + sid);
        if (enc == null) {
            return Optional.empty();
        }
        try {
            String json = crypto.decrypt(enc);
            return Optional.of(mapper.readValue(json, TokenBundle.class));
        } catch (Exception e) {
            log.warn("Cannot read session {}: {}", sid, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Make sure the access token is still valid. If it expired, silently refresh it
     * using the refresh token. The frontend never knows this happened.
     */
    public TokenBundle ensureFreshAccessToken(String sid, TokenBundle bundle) {
        long now = System.currentTimeMillis();
        if (bundle.getAccessTokenExpiresAt() > now + 5000) {
            return bundle;
        }
        log.debug("Access token expired for session {}, refreshing", sid);
        TokenResponse refreshed = keycloak.refresh(bundle.getRefreshToken());
        TokenBundle fresh = toBundle(refreshed);
        store(sid, fresh);
        return fresh;
    }

    /**
     * Session rotation against session fixation. The token bundle is re-bound to a brand
     * new session id, the old id is destroyed. Returns the new session id.
     */
    public String rotate(String oldSid, TokenBundle bundle) {
        String newSid = newSessionId();
        store(newSid, bundle);
        redis.delete(SESSION_PREFIX + oldSid);
        log.debug("Rotated session {} -> {}", oldSid, newSid);
        return newSid;
    }

    public void destroy(String sid) {
        read(sid).ifPresent(b -> keycloak.logout(b.getRefreshToken()));
        redis.delete(SESSION_PREFIX + sid);
    }

    // ---- helpers ----

    private void store(String sid, TokenBundle bundle) {
        try {
            String json = mapper.writeValueAsString(bundle);
            String enc = crypto.encrypt(json);
            redis.opsForValue().set(SESSION_PREFIX + sid, enc,
                    Duration.ofSeconds(props.getSession().getTtlSeconds()));
        } catch (Exception e) {
            throw new IllegalStateException("Cannot store session", e);
        }
    }

    private TokenBundle toBundle(TokenResponse tr) {
        long expiresAt = System.currentTimeMillis() + tr.getExpiresIn() * 1000L;
        String sub = JwtUtil.subject(tr.getAccessToken());
        String username = JwtUtil.preferredUsername(tr.getAccessToken());
        return new TokenBundle(tr.getAccessToken(), tr.getRefreshToken(), expiresAt, sub, username);
    }

    private String newSessionId() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }
}
