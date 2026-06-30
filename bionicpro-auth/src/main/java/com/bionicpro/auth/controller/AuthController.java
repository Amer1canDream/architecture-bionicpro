package com.bionicpro.auth.controller;

import com.bionicpro.auth.config.AppProperties;
import com.bionicpro.auth.model.TokenBundle;
import com.bionicpro.auth.model.TokenResponse;
import com.bionicpro.auth.service.KeycloakTokenService;
import com.bionicpro.auth.service.SessionService;
import com.bionicpro.auth.service.YandexProfileService;
import com.bionicpro.auth.util.CookieUtil;
import com.bionicpro.auth.util.PkceUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Auth endpoints. The whole Authorization Code + PKCE handshake runs here, on the server.
 * The frontend only deals with a session cookie.
 */
@Slf4j
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AppProperties props;
    private final SessionService sessions;
    private final KeycloakTokenService keycloak;
    private final YandexProfileService yandex;
    private final CookieUtil cookies;

    private String redirectUri() {
        return props.getPublicBaseUrl() + "/auth/callback";
    }

    /**
     * Step 1. Build the PKCE challenge, remember the verifier server side and bounce the
     * browser to Keycloak. The browser receives a redirect, no token, no client secret.
     */
    @GetMapping("/login")
    public ResponseEntity<Void> login() {
        String state = PkceUtil.randomState();
        String verifier = PkceUtil.generateCodeVerifier();
        String challenge = PkceUtil.deriveCodeChallengeS256(verifier);
        sessions.savePkce(state, verifier);

        URI authorize = UriComponentsBuilder
                        .fromUriString(props.getKeycloak().getPublicIssuerUri() + "/protocol/openid-connect/auth")
                        .queryParam("client_id", props.getKeycloak().getClientId())
                        .queryParam("response_type", "code")
                        .queryParam("scope", "openid profile email")
                        .queryParam("redirect_uri", redirectUri())
                        .queryParam("state", state)
                        .queryParam("code_challenge", challenge)
                        .queryParam("code_challenge_method", "S256")
                        .encode()
                        .build()
                        .toUri();

        return ResponseEntity.status(HttpStatus.FOUND).location(authorize).build();
    }

    /**
     * Step 2. Keycloak sent the browser back with a code. We exchange it for tokens
     * using the stored code_verifier, build a server session and set the cookie.
     */
    @GetMapping("/callback")
    public ResponseEntity<Void> callback(@RequestParam("code") String code,
                                         @RequestParam("state") String state) {
        Optional<String> verifier = sessions.consumePkce(state);
        if (verifier.isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        }

        TokenResponse tokens = keycloak.exchangeCode(code, verifier.get(), redirectUri());
        String sid = sessions.createSession(tokens);

        // If user came through Yandex broker and has not consented yet, send them to consent page
        String redirect = props.getFrontendUrl();
        if (yandex.isYandexLogin(tokens.getAccessToken())) {
            String sub = com.bionicpro.auth.util.JwtUtil.subject(tokens.getAccessToken());
            if (!yandex.hasConsent(sub)) {
                redirect = props.getFrontendUrl() + "/consent";
            }
        }

        ResponseCookie cookie = cookies.build(sid);
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .location(URI.create(redirect))
                .build();
    }

    /**
     * Returns who is logged in. Used by the frontend to render the UI.
     */
    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> me(@CookieValue(name = "${bionicpro.session.cookie-name}",
            required = false) String sid) {
        Optional<TokenBundle> bundle = sessions.read(sid);
        if (bundle.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        TokenBundle b = bundle.get();
        Map<String, Object> body = new HashMap<>();
        body.put("authenticated", true);
        body.put("username", b.getPreferredUsername());
        body.put("subject", b.getSubject());
        boolean yandexLogin = yandex.isYandexLogin(b.getAccessToken());
        body.put("yandexLogin", yandexLogin);
        body.put("needsConsent", yandexLogin && !yandex.hasConsent(b.getSubject()));
        return ResponseEntity.ok(body);
    }

    /**
     * Yandex consent. The user agreed to share Yandex profile data, so we persist it.
     */
    @PostMapping("/consent")
    public ResponseEntity<Map<String, Object>> consent(@CookieValue(name = "${bionicpro.session.cookie-name}",
            required = false) String sid) {
        Optional<TokenBundle> bundle = sessions.read(sid);
        if (bundle.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        yandex.storeProfileWithConsent(bundle.get().getAccessToken());
        return ResponseEntity.ok(Map.of("stored", true));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@CookieValue(name = "${bionicpro.session.cookie-name}",
            required = false) String sid) {
        if (sid != null) {
            sessions.destroy(sid);
        }
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookies.clear().toString())
                .build();
    }
}
