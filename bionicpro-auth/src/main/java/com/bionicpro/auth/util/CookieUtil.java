package com.bionicpro.auth.util;

import com.bionicpro.auth.config.AppProperties;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Builds the session cookie. It is HTTP-only and Secure, so JS in the browser cannot read it
 * and it only travels over https. The frontend gets a cookie, never a token.
 */
@Component
public class CookieUtil {

    private final AppProperties props;

    public CookieUtil(AppProperties props) {
        this.props = props;
    }

    public ResponseCookie build(String sid) {
        return ResponseCookie.from(props.getSession().getCookieName(), sid)
                .httpOnly(true)
                .secure(props.getSession().isCookieSecure())
                .sameSite(props.getSession().getCookieSameSite())
                .path("/")
                .maxAge(props.getSession().getTtlSeconds())
                .build();
    }

    public ResponseCookie clear() {
        return ResponseCookie.from(props.getSession().getCookieName(), "")
                .httpOnly(true)
                .secure(props.getSession().isCookieSecure())
                .sameSite(props.getSession().getCookieSameSite())
                .path("/")
                .maxAge(0)
                .build();
    }

    public String cookieName() {
        return props.getSession().getCookieName();
    }
}
