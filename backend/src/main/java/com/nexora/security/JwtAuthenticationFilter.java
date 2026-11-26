package com.nexora.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates requests that carry a valid token. An invalid or expired token leaves the request anonymous, so
 * the security chain answers 401 for protected endpoints.
 *
 * <p>Cookie-authenticated state-changing requests must send the X-Requested-With header. Browsers cannot attach
 * that header to cross-site requests without a CORS preflight, which blocks cross-site request forgery even if a
 * SameSite cookie policy is bypassed.
 *
 * <p>Not annotated as a Spring bean, so Spring Boot does not also register it as a servlet filter.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String CSRF_HEADER = "X-Requested-With";
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    private final JwtTokenProvider tokenProvider;
    private final SessionAuthenticator sessions;

    public JwtAuthenticationFilter(JwtTokenProvider tokenProvider, SessionAuthenticator sessions) {
        this.tokenProvider = tokenProvider;
        this.sessions = sessions;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = TokenResolver.resolve(request);
        if (token != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            if (TokenResolver.isCookieAuthenticated(request)
                    && !SAFE_METHODS.contains(request.getMethod())
                    && request.getHeader(CSRF_HEADER) == null) {
                response.setStatus(HttpStatus.FORBIDDEN.value());
                response.setContentType("application/json");
                response.getWriter().write("{\"status\":403,\"title\":\"Forbidden\","
                        + "\"detail\":\"Missing request header for a cookie-authenticated request.\"}");
                return;
            }
            try {
                Claims claims = tokenProvider.parseClaims(token);
                SecurityContextHolder.getContext().setAuthentication(sessions.authenticate(claims));
            } catch (JwtException | IllegalArgumentException | AuthenticationException ex) {
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }
}
