package com.bionicpro.auth.service;

import com.bionicpro.auth.model.YandexProfile;
import com.bionicpro.auth.repo.YandexProfileRepository;
import com.bionicpro.auth.util.JwtUtil;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;

/**
 * Handles the Yandex ID side. When a user logs in through the Yandex identity provider
 * (Keycloak identity brokering), Keycloak maps the Yandex profile claims into the token.
 * After the user gives consent we persist the profile so the service can use it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class YandexProfileService {

    private final YandexProfileRepository repo;

    /**
     * Does the access token say the login came through Yandex broker?
     */
    public boolean isYandexLogin(String accessToken) {
        JsonNode payload = JwtUtil.readPayload(accessToken);
        String idp = payload.path("identity_provider").asText("");
        return "yandex".equalsIgnoreCase(idp);
    }

    public boolean hasConsent(String sub) {
        return repo.findById(sub).map(YandexProfile::isConsentGiven).orElse(false);
    }

    /**
     * Persist the Yandex profile data taken from the brokered token claims.
     */
    public void storeProfileWithConsent(String accessToken) {
        JsonNode payload = JwtUtil.readPayload(accessToken);
        String sub = payload.path("sub").asText();

        YandexProfile p = repo.findById(sub).orElseGet(YandexProfile::new);
        boolean isNew = p.getCreatedAt() == null;

        p.setKeycloakSub(sub);
        p.setYandexLogin(payload.path("preferred_username").asText(null));
        p.setDisplayName(payload.path("name").asText(null));
        p.setEmail(payload.path("email").asText(null));
        p.setConsentGiven(true);
        if (isNew) {
            p.setCreatedAt(Instant.now());
        }
        p.setUpdatedAt(Instant.now());
        repo.save(p);
        log.info("Stored Yandex profile for sub {} after consent", sub);
    }

    public Optional<YandexProfile> get(String sub) {
        return repo.findById(sub);
    }
}
