package com.nexora.security;

import org.springframework.http.ResponseCookie;

/** Builds the session cookie. HttpOnly keeps it away from scripts, and SameSite=Strict stops cross-site sends. */
public final class SessionCookies {

    private SessionCookies() {
    }

    public static ResponseCookie issue(String token, long maxAgeSeconds, boolean secure) {
        return ResponseCookie.from(TokenResolver.COOKIE_NAME, token)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path("/")
                .maxAge(maxAgeSeconds)
                .build();
    }

    public static ResponseCookie clear(boolean secure) {
        return ResponseCookie.from(TokenResolver.COOKIE_NAME, "")
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path("/")
                .maxAge(0)
                .build();
    }
}
