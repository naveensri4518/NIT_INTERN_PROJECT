package com.nexora.service;

import com.nexora.dto.auth.AuthDtos.ChangePasswordRequest;
import com.nexora.dto.auth.AuthDtos.CurrentUserResponse;
import com.nexora.dto.auth.AuthDtos.LoginRequest;
import com.nexora.dto.auth.AuthDtos.LoginResponse;
import com.nexora.dto.auth.AuthDtos.RegisterRequest;
import com.nexora.dto.auth.AuthDtos.RegistrationResponse;
import com.nexora.entity.User;
import com.nexora.security.JwtProperties;
import com.nexora.security.JwtTokenProvider;
import io.jsonwebtoken.Claims;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sign-in, registration, sign-out and password change. Methods that verify a password are not wrapped in a
 * transaction, so a failed attempt is committed even though the request is rejected.
 */
@Service
public class AuthService {

    private static final String REGISTRATION_MESSAGE =
            "Thank you. Your account has been created and is waiting for administrator approval.";

    /** Token and response body for the caller. The controller turns the token into the session cookie. */
    public record LoginResult(String token, LoginResponse body) {
    }

    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider tokenProvider;
    private final JwtProperties jwtProperties;
    private final UserService userService;
    private final SessionService sessionService;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public AuthService(AuthenticationManager authenticationManager,
                       JwtTokenProvider tokenProvider,
                       JwtProperties jwtProperties,
                       UserService userService,
                       SessionService sessionService,
                       CurrentUserService currentUser,
                       AuditService audit) {
        this.authenticationManager = authenticationManager;
        this.tokenProvider = tokenProvider;
        this.jwtProperties = jwtProperties;
        this.userService = userService;
        this.sessionService = sessionService;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    public LoginResult login(LoginRequest request) {
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.username(), request.password()));
        } catch (BadCredentialsException ex) {
            userService.recordFailedLogin(request.username());
            audit.record(request.username(), "LOGIN_FAILED", "USER", null, "Invalid credentials");
            throw ex;
        } catch (LockedException | DisabledException ex) {
            audit.record(request.username(), "LOGIN_BLOCKED", "USER", null, ex.getClass().getSimpleName());
            throw ex;
        }

        User user = userService.recordSuccessfulLogin(request.username());
        audit.record(user.getUsername(), "LOGIN", "USER", String.valueOf(user.getId()), "Signed in");

        String token = tokenProvider.generateToken(user.getUsername(), user.getTokenVersion());
        LoginResponse body = new LoginResponse(
                token,
                "Bearer",
                jwtProperties.expirationMinutes() * 60,
                CurrentUserResponse.from(user));
        return new LoginResult(token, body);
    }

    public RegistrationResponse register(RegisterRequest request) {
        userService.register(request);
        return new RegistrationResponse(REGISTRATION_MESSAGE);
    }

    /** Revokes the presented token. Other sessions of the same user are not affected. */
    @Transactional
    public void logout(String token) {
        Claims claims = tokenProvider.parseClaims(token);
        sessionService.revoke(claims);
        audit.record(claims.getSubject(), "LOGOUT", "USER", null, "Signed out; token revoked");
    }

    public void changePassword(String username, ChangePasswordRequest request) {
        userService.changePassword(username, request);
    }

    @Transactional(readOnly = true)
    public CurrentUserResponse me() {
        return CurrentUserResponse.from(currentUser.current());
    }
}
