package com.nexora.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;

/**
 * Finds the access token on a request. The Authorization header is checked first, so API clients can send a
 * bearer token. The browser uses an HttpOnly session cookie that scripts cannot read.
 */
public final class TokenResolver {

    public static final String COOKIE_NAME = "NEXORA_SESSION";
    private static final String BEARER_PREFIX = "Bearer ";

    private TokenResolver() {
    }

    public static String resolve(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            String token = header.substring(BEARER_PREFIX.length()).trim();
            return token.isEmpty() ? null : token;
        }
        return fromCookie(request);
    }

    /** True when the token came from the session cookie rather than an Authorization header. */
    public static boolean isCookieAuthenticated(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        return (header == null || !header.startsWith(BEARER_PREFIX)) && fromCookie(request) != null;
    }

    private static String fromCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
