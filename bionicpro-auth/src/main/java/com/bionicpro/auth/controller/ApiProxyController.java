package com.bionicpro.auth.controller;

import com.bionicpro.auth.config.AppProperties;
import com.bionicpro.auth.model.TokenBundle;
import com.bionicpro.auth.service.SessionService;
import com.bionicpro.auth.util.CookieUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.Optional;

/**
 * Every call to a protected resource goes through here.
 * Flow per request:
 *   1. validate the session cookie
 *   2. refresh the access token if it has expired (silent, server side)
 *   3. rotate the session id (defence against session fixation), set a new cookie
 *   4. proxy the request to reports-api with the Bearer access token
 * The browser never sees the access token, only an ever changing session cookie.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class ApiProxyController {

    private final SessionService sessions;
    private final CookieUtil cookies;
    private final WebClient webClient;
    private final AppProperties props;

    @RequestMapping("/api/**")
    public ResponseEntity<String> proxy(HttpServletRequest request,
                                        @CookieValue(name = "${bionicpro.session.cookie-name}",
                                                required = false) String sid) {

        Optional<TokenBundle> current = sessions.read(sid);
        if (current.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("no valid session");
        }

        // step 2: refresh access token if needed
        TokenBundle bundle = sessions.ensureFreshAccessToken(sid, current.get());

        // step 3: rotate session id and re-bind tokens to it
        String newSid = sessions.rotate(sid, bundle);
        ResponseCookie rotated = cookies.build(newSid);

        // step 4: proxy downstream with the access token
        String downstreamPath = request.getRequestURI();
        String url = props.getDownstream().getReportsApi() + downstreamPath;

        try {
            ResponseEntity<String> downstream = webClient.method(
                            org.springframework.http.HttpMethod.valueOf(request.getMethod()))
                    .uri(url)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bundle.getAccessToken())
                    .retrieve()
                    .toEntity(String.class)
                    .block();

            String body = downstream != null ? downstream.getBody() : "";
            return ResponseEntity.status(downstream != null ? downstream.getStatusCode() : HttpStatus.OK)
                    .header(HttpHeaders.SET_COOKIE, rotated.toString())
                    .header("X-Session-Rotated", "true")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body);
        } catch (Exception e) {
            log.warn("Downstream call failed: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .header(HttpHeaders.SET_COOKIE, rotated.toString())
                    .body("downstream error");
        }
    }
}
