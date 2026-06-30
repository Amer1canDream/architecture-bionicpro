package com.bionicpro.auth.service;

import com.bionicpro.auth.config.AppProperties;
import com.bionicpro.auth.model.TokenResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * All direct talking to Keycloak token endpoint lives here.
 * The frontend never calls these methods, only the BFF does.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KeycloakTokenService {

    private final AppProperties props;
    private final RestClient restClient;

    private String tokenEndpoint() {
        return props.getKeycloak().getIssuerUri() + "/protocol/openid-connect/token";
    }

    public String logoutEndpoint() {
        return props.getKeycloak().getPublicIssuerUri() + "/protocol/openid-connect/logout";
    }

    /**
     * Exchange the authorization code for tokens, completing the PKCE flow with code_verifier.
     */
    public TokenResponse exchangeCode(String code, String codeVerifier, String redirectUri) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", redirectUri);
        form.add("client_id", props.getKeycloak().getClientId());
        form.add("client_secret", props.getKeycloak().getClientSecret());
        form.add("code_verifier", codeVerifier);

        return restClient.post()
                .uri(tokenEndpoint())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(TokenResponse.class);
    }

    /**
     * Use the refresh token to mint a fresh access token when the old one expires.
     */
    public TokenResponse refresh(String refreshToken) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        form.add("client_id", props.getKeycloak().getClientId());
        form.add("client_secret", props.getKeycloak().getClientSecret());

        return restClient.post()
                .uri(tokenEndpoint())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(TokenResponse.class);
    }

    public void logout(String refreshToken) {
        try {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("client_id", props.getKeycloak().getClientId());
            form.add("client_secret", props.getKeycloak().getClientSecret());
            form.add("refresh_token", refreshToken);
            restClient.post()
                    .uri(props.getKeycloak().getIssuerUri() + "/protocol/openid-connect/logout")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception e) {
            log.warn("Keycloak logout call failed: {}", e.getMessage());
        }
    }
}
