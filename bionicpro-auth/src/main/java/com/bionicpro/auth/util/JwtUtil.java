package com.bionicpro.auth.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Reads claims from a JWT payload. We do not verify the signature here because the token
 * was just received directly from Keycloak over a trusted server to server channel.
 * Verification of incoming user tokens is the resource server job.
 */
public final class JwtUtil {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private JwtUtil() {
    }

    public static JsonNode readPayload(String jwt) {
        try {
            String[] parts = jwt.split("\\.");
            byte[] decoded = Base64.getUrlDecoder().decode(parts[1]);
            return MAPPER.readTree(new String(decoded, StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalArgumentException("Bad JWT", e);
        }
    }

    public static String subject(String jwt) {
        JsonNode n = readPayload(jwt);
        return n.path("sub").asText(null);
    }

    public static String preferredUsername(String jwt) {
        JsonNode n = readPayload(jwt);
        return n.path("preferred_username").asText(null);
    }
}
