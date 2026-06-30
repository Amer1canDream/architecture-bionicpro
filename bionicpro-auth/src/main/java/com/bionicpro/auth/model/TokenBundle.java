package com.bionicpro.auth.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The token bundle that lives only on the server side, encrypted in Redis.
 * The browser never sees these values.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TokenBundle {
    private String accessToken;
    private String refreshToken;
    // epoch millis when the current access token expires
    private long accessTokenExpiresAt;
    private String subject;
    private String preferredUsername;
}
