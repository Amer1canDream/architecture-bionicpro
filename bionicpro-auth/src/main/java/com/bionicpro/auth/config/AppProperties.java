package com.bionicpro.auth.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "bionicpro")
public class AppProperties {

    private String publicBaseUrl;
    private String frontendUrl;
    private Keycloak keycloak = new Keycloak();
    private Session session = new Session();
    private Crypto crypto = new Crypto();
    private Downstream downstream = new Downstream();

    @Data
    public static class Keycloak {
        private String issuerUri;
        private String publicIssuerUri;
        private String clientId;
        private String clientSecret;
    }

    @Data
    public static class Session {
        private long ttlSeconds;
        private String cookieName;
        private boolean cookieSecure;
        private String cookieSameSite;
    }

    @Data
    public static class Crypto {
        private String aesKeyBase64;
    }

    @Data
    public static class Downstream {
        private String reportsApi;
    }
}
