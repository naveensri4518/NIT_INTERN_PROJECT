package com.nexora.controller;

import com.nexora.config.AuthProperties;
import com.nexora.dto.auth.AuthDtos.ChangePasswordRequest;
import com.nexora.dto.auth.AuthDtos.CurrentUserResponse;
import com.nexora.dto.auth.AuthDtos.LoginRequest;
import com.nexora.dto.auth.AuthDtos.LoginResponse;
import com.nexora.dto.auth.AuthDtos.RegisterRequest;
import com.nexora.dto.auth.AuthDtos.RegistrationResponse;
import com.nexora.security.SessionCookies;
import com.nexora.security.TokenResolver;
import com.nexora.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AuthProperties authProperties;
    private final long sessionSeconds;

    public AuthController(AuthService authService,
                          AuthProperties authProperties,
                          com.nexora.security.JwtTokenProvider tokenProvider) {
        this.authService = authService;
        this.authProperties = authProperties;
        this.sessionSeconds = tokenProvider.validity().toSeconds();
    }

    /** Verifies credentials, sets the HttpOnly session cookie, and returns the same token in the body for API clients. */
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthService.LoginResult result = authService.login(request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, SessionCookies.issue(
                        result.token(), sessionSeconds, authProperties.cookieSecure()).toString())
                .body(result.body());
    }

    /** Public registration. Creates an inactive account with no role. The request cannot set roles. */
    @PostMapping("/register")
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.CREATED)
    public RegistrationResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @GetMapping("/me")
    public CurrentUserResponse me() {
        return authService.me();
    }

    /** Revokes the current token and clears the session cookie. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        String token = TokenResolver.resolve(request);
        if (token != null) {
            authService.logout(token);
        }
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, SessionCookies.clear(authProperties.cookieSecure()).toString())
                .build();
    }

    /** Changes the caller's own password. All sessions end, so the caller must sign in again. */
    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                               Authentication authentication) {
        authService.changePassword(authentication.getName(), request);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, SessionCookies.clear(authProperties.cookieSecure()).toString())
                .build();
    }
}
